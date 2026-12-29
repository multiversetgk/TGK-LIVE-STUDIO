package com.tgk.studio.engine

import android.content.Context
import android.media.projection.MediaProjection
import androidx.camera.core.CameraSelector
import androidx.lifecycle.LifecycleOwner
import com.tgk.studio.core.audio.AudioPcmMixer
import com.tgk.studio.core.audio.AudioRecordCaptureEngine
import com.tgk.studio.core.audio.InternalAudioPlaybackCaptureEngine
import com.tgk.studio.core.audio.MixerInputChannel
import com.tgk.studio.core.audio.PcmFifo
import com.tgk.studio.core.coroutines.DispatcherProvider
import com.tgk.studio.core.media.capture.CameraXCaptureSource
import com.tgk.studio.core.media.capture.MediaProjectionCaptureSource
import com.tgk.studio.core.media.capture.VideoCaptureSource
import com.tgk.studio.core.media.codec.EncodedAudioPacket
import com.tgk.studio.core.media.codec.EncodedVideoPacket
import com.tgk.studio.core.media.codec.HardwareEncoderQuotaManager
import com.tgk.studio.core.media.codec.MediaCodecAudioEncoder
import com.tgk.studio.core.media.codec.MediaCodecVideoEncoder
import com.tgk.studio.core.media.gl.GlEsVideoCompositor
import com.tgk.studio.core.media.gl.VideoCompositor
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.streaming.MediaEngine
import com.tgk.studio.domain.streaming.StreamLifecycleState
import com.tgk.studio.domain.streaming.StreamRuntimeTelemetry
import com.tgk.studio.domain.streaming.StreamSessionConfig
import com.tgk.studio.domain.streaming.StreamStateMachine
import com.tgk.studio.domain.streaming.VideoSourceKind
import com.tgk.studio.integrations.rtmp.AndroidNetworkAvailabilityObserver
import com.tgk.studio.integrations.rtmp.NetworkAvailabilityObserver
import com.tgk.studio.integrations.rtmp.ReconnectCoordinator
import com.tgk.studio.integrations.rtmp.RtmpEndpointParser
import com.tgk.studio.integrations.rtmp.RtmpSocketTransport
import com.tgk.studio.integrations.rtmp.StreamTransport
import com.tgk.studio.permissions.StudioPermissionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production native MediaEngine orchestrating 4 strictly independent layers:
 * 1. Capture Layer: CameraXCaptureSource / MediaProjectionCaptureSource + AudioRecord / AudioPlaybackCapture
 * 2. Composition Layer: GlEsVideoCompositor (EGL14 + OpenGL ES 2.0 OES textures)
 * 3. Encoding Layer: MediaCodecVideoEncoder (with HardwareEncoderQuotaManager) + MediaCodecAudioEncoder
 * 4. Transport Layer: RtmpSocketTransport (TCP/TLS RTMP/RTMPS) + ReconnectCoordinator
 *
 * Never fakes a live connection; rolls back all partial resources on any startup or runtime error.
 */
@Singleton
class TgkMediaEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val permissionManager: StudioPermissionManager,
    private val quotaManager: HardwareEncoderQuotaManager,
    private val secretStore: KeystoreSecretStore,
) : MediaEngine {

    private val engineScope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val lifecycleMutex = Mutex()
    private val stateMachine = StreamStateMachine()

    private val _lifecycleState = MutableStateFlow<StreamLifecycleState>(StreamLifecycleState.Idle)
    override val lifecycleState: StateFlow<StreamLifecycleState> = _lifecycleState.asStateFlow()

    private val _telemetry = MutableStateFlow(StreamRuntimeTelemetry())
    override val telemetry: StateFlow<StreamRuntimeTelemetry> = _telemetry.asStateFlow()

    // Attached host lifecycle hooks for lifecycle recovery across rotation / service rebinding
    @Volatile private var lifecycleOwnerProvider: () -> LifecycleOwner? = { null }
    @Volatile private var mediaProjectionProvider: () -> MediaProjection? = { null }

    // Independent layer instances
    private var activeConfig: StreamSessionConfig? = null
    private var videoCaptureSource: VideoCaptureSource? = null
    private var compositor: VideoCompositor? = null
    private var compositorInput: android.view.Surface? = null
    private var videoEncoder: MediaCodecVideoEncoder? = null
    private var audioEncoder: MediaCodecAudioEncoder? = null
    private var micCapture: AudioRecordCaptureEngine? = null
    private var internalAudioCapture: InternalAudioPlaybackCaptureEngine? = null
    private var transport: StreamTransport? = null
    private var networkObserver: NetworkAvailabilityObserver? = null
    private var reconnectJob: Job? = null

    // ~250 ms of 48 kHz stereo; mic thread pulls from it so game audio never drops chunks
    private val internalPcmFifo = PcmFifo(48_000 * 2 / 4)
    @Volatile private var cachedVideoConfigPacket: EncodedVideoPacket? = null
    @Volatile private var cachedAudioConfigPacket: EncodedAudioPacket? = null

    // Packets are delivered by ONE consumer per stream so they reach the wire in encoder order
    // (a coroutine per packet on a multi-threaded dispatcher can reorder frames and timestamps).
    private var videoQueue: Channel<EncodedVideoPacket>? = null
    private var audioQueue: Channel<EncodedAudioPacket>? = null
    private var sendJobs: List<Job> = emptyList()
    @Volatile private var activeDecryptedStreamKey: String? = null

    fun attachHostProviders(
        lifecycleOwner: () -> LifecycleOwner?,
        mediaProjection: () -> MediaProjection?,
    ) {
        lifecycleOwnerProvider = lifecycleOwner
        mediaProjectionProvider = mediaProjection
    }

    override suspend fun startSession(config: StreamSessionConfig): TgkResult<Unit> =
        lifecycleMutex.withLock {
            // 1. Explicit user permission preflight — never bypass OS consent
            val preflight = permissionManager.evaluatePreflight(config)
            if (!preflight.isSatisfied) {
                transition(
                    StreamLifecycleState.AwaitingPermissions(
                        missingPermissions = preflight.missingRuntimePermissions,
                        requiresMediaProjectionConsent = preflight.needsMediaProjectionConsent,
                    ),
                )
                // Show the OS dialogs; runtime permissions first, then (only afterwards) screen-capture consent.
                if (preflight.missingRuntimePermissions.isNotEmpty()) {
                    permissionManager.requestRuntimePermissions(preflight.missingRuntimePermissions)
                } else if (preflight.needsMediaProjectionConsent) {
                    permissionManager.requestScreenCapture()
                }
                return@withLock TgkResult.Failure(
                    TgkError.Authentication(
                        code = "PERMISSIONS_REQUIRED",
                        userMessage = "Explicit Android runtime permissions and/or MediaProjection consent are required.",
                    ),
                )
            }

            // 2. Validate RTMP endpoint and decrypt stream key from Android Keystore
            val parsedEndpoint = when (val parsed = RtmpEndpointParser.parse(config.target.ingestUrl)) {
                is TgkResult.Failure -> return@withLock failAndTeardown(parsed.error, recoverable = true)
                is TgkResult.Success -> parsed.data
            }

            val plainStreamKey = when (
                val decrypted = secretStore.decrypt(
                    alias = config.target.keystoreSecretAlias,
                    encodedPayload = config.target.encryptedStreamKey,
                )
            ) {
                is TgkResult.Failure -> return@withLock failAndTeardown(decrypted.error, recoverable = false)
                is TgkResult.Success -> decrypted.data
            }

            activeConfig = config
            activeDecryptedStreamKey = plainStreamKey
            _telemetry.value = StreamRuntimeTelemetry()

            transition(StreamLifecycleState.Preparing("Allocating hardware MediaCodec encoder"))
            startSendQueues()

            // 3. Encoding Layer (hardware capability discovery + quota enforcement)
            val vEncoder = MediaCodecVideoEncoder(quotaManager)
            val encoderSurfaceResult = vEncoder.start(
                request = config.videoEncode,
                onPacket = { packet -> handleEncodedVideoPacket(packet) },
                onError = { error -> handleAsyncPipelineError(error) },
            )
            val encoderSurface = when (encoderSurfaceResult) {
                is TgkResult.Failure -> {
                    vEncoder.stopAndRelease()
                    return@withLock failAndTeardown(encoderSurfaceResult.error, recoverable = true)
                }
                is TgkResult.Success -> encoderSurfaceResult.data
            }
            videoEncoder = vEncoder

            val aEncoder = MediaCodecAudioEncoder()
            if (config.audioCapture.enableMicrophone || config.audioCapture.enableInternalAudio) {
                val audioEncStart = aEncoder.start(
                    sampleRateHz = config.audioCapture.sampleRateHz,
                    channelCount = config.audioCapture.channelCount,
                    bitrateBps = config.audioCapture.bitrateBps,
                )
                if (audioEncStart is TgkResult.Failure) {
                    aEncoder.stopAndRelease()
                    return@withLock failAndTeardown(audioEncStart.error, recoverable = true)
                }
                audioEncoder = aEncoder
            }

            // 4. OpenGL ES Composition Layer
            transition(StreamLifecycleState.Preparing("Initializing OpenGL ES compositor"))
            val glCompositor = GlEsVideoCompositor()
            val compositorInputSurface = when (
                val glResult = glCompositor.start(
                    encoderInputSurface = encoderSurface,
                    outputWidth = config.videoEncode.width,
                    outputHeight = config.videoEncode.height,
                )
            ) {
                is TgkResult.Failure -> {
                    glCompositor.release()
                    return@withLock failAndTeardown(glResult.error, recoverable = true)
                }
                is TgkResult.Success -> glResult.data
            }
            compositor = glCompositor
            compositorInput = compositorInputSurface

            // 5. Capture Layer (CameraX or MediaProjection + AudioRecord / AudioPlaybackCapture)
            transition(StreamLifecycleState.Preparing("Starting native capture source"))
            val captureSource = createVideoCaptureSource(config.videoSource)
            val densityDpi = context.resources.displayMetrics.densityDpi
            val captureStart = captureSource.startCapture(
                targetSurface = compositorInputSurface,
                width = config.videoEncode.width,
                height = config.videoEncode.height,
                densityDpi = densityDpi,
            )
            if (captureStart is TgkResult.Failure) {
                captureSource.stopCapture()
                return@withLock failAndTeardown(captureStart.error, recoverable = true)
            }
            videoCaptureSource = captureSource

            val audioStartResult = startAudioCaptureLayers(config)
            if (audioStartResult is TgkResult.Failure) {
                return@withLock failAndTeardown(audioStartResult.error, recoverable = true)
            }

            // 6. Real RTMP / RTMPS Transport Layer (NEVER fakes success)
            transition(StreamLifecycleState.Connecting(parsedEndpoint.host, attempt = 1))
            val observer = AndroidNetworkAvailabilityObserver(context).also { it.startObserving() }
            networkObserver = observer

            val rtmpTransport = RtmpSocketTransport(ioDispatcher = dispatchers.io)
            transport = rtmpTransport

            return@withLock when (val connectRes = rtmpTransport.connect(config.target.ingestUrl, plainStreamKey)) {
                is TgkResult.Failure -> failAndTeardown(connectRes.error, recoverable = true)
                is TgkResult.Success -> {
                    // The encoders emitted SPS/PPS and the AAC config before the link existed; a player
                    // cannot decode anything without these sequence headers, so send them first.
                    cachedVideoConfigPacket?.let { rtmpTransport.sendVideo(it) }
                    cachedAudioConfigPacket?.let { rtmpTransport.sendAudio(it) }
                    val encoderName = vEncoder.encoderName ?: "unknown"
                    _telemetry.update {
                        it.copy(
                            activeVideoEncoderName = encoderName,
                            activeAudioEncoderName = audioEncoder?.encoderName,
                        )
                    }
                    transition(
                        StreamLifecycleState.Live(
                            endpointHost = parsedEndpoint.host,
                            encoderName = encoderName,
                            isHardwareAccelerated = vEncoder.isHardwareAccelerated,
                            startedAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                    vEncoder.requestKeyFrame()
                    TgkResult.Success(Unit)
                }
            }
        }

    override suspend fun switchVideoSource(source: VideoSourceKind): TgkResult<Unit> =
        lifecycleMutex.withLock {
            val currentConfig = activeConfig
                ?: return@withLock TgkResult.Failure(
                    TgkError.Validation(
                        code = "NO_ACTIVE_SESSION",
                        userMessage = "Cannot switch video source while no broadcast session is active.",
                        field = "videoSource",
                    ),
                )
            val updated = currentConfig.copy(videoSource = source)
            val preflight = permissionManager.evaluatePreflight(updated)
            if (!preflight.isSatisfied) {
                return@withLock TgkResult.Failure(
                    TgkError.Authentication(
                        code = "PERMISSIONS_REQUIRED",
                        userMessage = "Grant required permission before switching to $source.",
                    ),
                )
            }
            val surface = compositorInput
                ?: return@withLock TgkResult.Failure(
                    TgkError.Validation(
                        code = "NO_ACTIVE_SESSION",
                        userMessage = "Cannot switch video source while no broadcast session is active.",
                        field = "videoSource",
                    ),
                )
            // The compositor owns one persistent input surface, so the encoder/RTMP side keeps running
            // while the capture source behind it is swapped.
            val width = currentConfig.videoEncode.width
            val height = currentConfig.videoEncode.height
            val densityDpi = context.resources.displayMetrics.densityDpi
            videoCaptureSource?.stopCapture()
            videoCaptureSource = null

            val replacement = createVideoCaptureSource(source)
            val started = replacement.startCapture(surface, width, height, densityDpi)
            if (started is TgkResult.Failure) {
                replacement.stopCapture()
                // Best effort: bring the previous source back so the stream does not go black.
                val restore = createVideoCaptureSource(currentConfig.videoSource)
                if (restore.startCapture(surface, width, height, densityDpi) is TgkResult.Success) {
                    videoCaptureSource = restore
                }
                return@withLock started
            }
            videoCaptureSource = replacement
            activeConfig = updated
            TgkResult.Success(Unit)
        }

    override suspend fun stopSession(reason: String): TgkResult<Unit> =
        lifecycleMutex.withLock {
            if (_lifecycleState.value is StreamLifecycleState.Idle) {
                return@withLock TgkResult.Success(Unit)
            }
            transition(StreamLifecycleState.Stopping)
            teardownPipelineLocked()
            stateMachine.forceResetToIdle()
            _lifecycleState.value = StreamLifecycleState.Idle
            TgkResult.Success(Unit)
        }

    override suspend fun release() {
        stopSession(reason = "engine_release")
        engineScope.cancel()
    }

    private fun createVideoCaptureSource(kind: VideoSourceKind): VideoCaptureSource =
        when (kind) {
            VideoSourceKind.CAMERA_FRONT -> CameraXCaptureSource(
                context = context,
                lifecycleOwnerProvider = lifecycleOwnerProvider,
                lensFacing = CameraSelector.LENS_FACING_FRONT,
            )

            VideoSourceKind.CAMERA_BACK -> CameraXCaptureSource(
                context = context,
                lifecycleOwnerProvider = lifecycleOwnerProvider,
                lensFacing = CameraSelector.LENS_FACING_BACK,
            )

            VideoSourceKind.SCREEN_CAPTURE -> MediaProjectionCaptureSource(
                mediaProjectionProvider = mediaProjectionProvider,
                onProjectionRevoked = {
                    engineScope.launch {
                        stopSession(reason = "media_projection_revoked")
                    }
                },
            )
        }

    private fun startAudioCaptureLayers(config: StreamSessionConfig): TgkResult<Unit> {
        val audioCfg = config.audioCapture
        if (audioCfg.enableInternalAudio) {
            val internalEngine = InternalAudioPlaybackCaptureEngine(context, dispatchers.io)
            val res = internalEngine.start(
                scope = engineScope,
                mediaProjection = mediaProjectionProvider(),
                sampleRateHz = audioCfg.sampleRateHz,
                channelCount = audioCfg.channelCount,
                onChunk = { chunk ->
                    internalPcmFifo.write(chunk.samples)
                    _telemetry.update { it.copy(internalAudioRmsDbfs = chunk.rmsDbfs) }
                    if (!audioCfg.enableMicrophone) {
                        encodeAndSendMixedAudio(chunk.samples, chunk.presentationTimeUs)
                    }
                },
                onError = { err -> handleAsyncPipelineError(err) },
            )
            if (res is TgkResult.Failure) {
                internalEngine.stopAndRelease()
                return res
            }
            internalAudioCapture = internalEngine
        }

        if (audioCfg.enableMicrophone) {
            val micEngine = AudioRecordCaptureEngine(context, dispatchers.io)
            val res = micEngine.start(
                scope = engineScope,
                sampleRateHz = audioCfg.sampleRateHz,
                channelCount = audioCfg.channelCount,
                preferredDeviceId = audioCfg.preferredMicDeviceId,
                onChunk = { chunk ->
                    _telemetry.update { it.copy(micRmsDbfs = chunk.rmsDbfs) }
                    val internalSamples = internalPcmFifo.read(chunk.samples.size)
                    val mixed = if (internalSamples != null) {
                        AudioPcmMixer.mix(
                            listOf(
                                MixerInputChannel(chunk.samples),
                                MixerInputChannel(internalSamples),
                            ),
                        )
                    } else {
                        chunk.samples
                    }
                    encodeAndSendMixedAudio(mixed, chunk.presentationTimeUs)
                },
                onError = { err -> handleAsyncPipelineError(err) },
            )
            if (res is TgkResult.Failure) {
                micEngine.stopAndRelease()
                return res
            }
            micCapture = micEngine
        }
        return TgkResult.Success(Unit)
    }

    private fun encodeAndSendMixedAudio(samples: ShortArray, ptsUs: Long) {
        val pcmBytes = AudioPcmMixer.shortsToLittleEndianBytes(samples)
        audioEncoder?.encodePcmFrame(pcmBytes, ptsUs) { packet ->
            if (packet.isCodecConfig) cachedAudioConfigPacket = packet
            if (_lifecycleState.value is StreamLifecycleState.Live) audioQueue?.trySend(packet)
        }
    }

    private fun startSendQueues() {
        // Short queues keep the stream live: if the network stalls we drop old frames instead of building seconds of delay.
        val vq = Channel<EncodedVideoPacket>(capacity = 45, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        val aq = Channel<EncodedAudioPacket>(capacity = 150, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        videoQueue = vq
        audioQueue = aq
        sendJobs = listOf(
            engineScope.launch(dispatchers.io) { for (packet in vq) deliverVideo(packet) },
            engineScope.launch(dispatchers.io) { for (packet in aq) deliverAudio(packet) },
        )
    }

    private suspend fun deliverVideo(packet: EncodedVideoPacket) {
        if (_lifecycleState.value !is StreamLifecycleState.Live) return
        val activeTransport = transport ?: return
        when (val sent = activeTransport.sendVideo(packet)) {
            is TgkResult.Success -> {
                _telemetry.update {
                    it.copy(
                        encodedVideoFrames = it.encodedVideoFrames + 1,
                        bytesTransmitted = it.bytesTransmitted + sent.data,
                    )
                }
            }

            is TgkResult.Failure -> {
                _telemetry.update { it.copy(droppedVideoFrames = it.droppedVideoFrames + 1) }
                triggerReconnectIfLive(sent.error.userMessage)
            }
        }
    }

    private suspend fun deliverAudio(packet: EncodedAudioPacket) {
        if (_lifecycleState.value !is StreamLifecycleState.Live) return
        val activeTransport = transport ?: return
        when (val sent = activeTransport.sendAudio(packet)) {
            is TgkResult.Success -> {
                _telemetry.update {
                    it.copy(
                        encodedAudioFrames = it.encodedAudioFrames + 1,
                        bytesTransmitted = it.bytesTransmitted + sent.data,
                    )
                }
            }

            is TgkResult.Failure -> triggerReconnectIfLive(sent.error.userMessage)
        }
    }

    private fun handleEncodedVideoPacket(packet: EncodedVideoPacket) {
        if (packet.isCodecConfig) cachedVideoConfigPacket = packet
        // Frames produced while connecting / reconnecting are stale by the time the link is up: drop them.
        if (_lifecycleState.value is StreamLifecycleState.Live) videoQueue?.trySend(packet)
    }

    private fun triggerReconnectIfLive(reason: String) {
        // A send failing while we are still connecting (or already reconnecting) is expected, not a drop.
        if (_lifecycleState.value !is StreamLifecycleState.Live) return
        if (reconnectJob?.isActive == true) return
        val config = activeConfig ?: return
        val key = activeDecryptedStreamKey ?: return
        val observer = networkObserver ?: return
        val activeTransport = transport ?: return

        reconnectJob = engineScope.launch {
            val parsed = RtmpEndpointParser.parse(config.target.ingestUrl)
            val host = (parsed as? TgkResult.Success)?.data?.host ?: "ingest"
            val coordinator = ReconnectCoordinator(observer)

            val outcome = coordinator.executeWithReconnect(
                policy = config.reconnectPolicy,
                onSchedulingAttempt = { attempt, delayMs ->
                    transition(
                        StreamLifecycleState.Reconnecting(
                            endpointHost = host,
                            attempt = attempt,
                            maxAttempts = config.reconnectPolicy.maxAttempts,
                            nextRetryDelayMs = delayMs,
                            reason = reason,
                        ),
                    )
                },
                attemptConnect = { attempt ->
                    transition(StreamLifecycleState.Connecting(host, attempt))
                    when (val res = activeTransport.connect(config.target.ingestUrl, key)) {
                        is TgkResult.Failure -> res
                        is TgkResult.Success -> {
                            cachedVideoConfigPacket?.let { activeTransport.sendVideo(it) }
                            cachedAudioConfigPacket?.let { activeTransport.sendAudio(it) }
                            videoEncoder?.requestKeyFrame()
                            TgkResult.Success(Unit)
                        }
                    }
                },
            )

            when (outcome) {
                is TgkResult.Success -> {
                    val vEnc = videoEncoder
                    transition(
                        StreamLifecycleState.Live(
                            endpointHost = host,
                            encoderName = vEnc?.encoderName ?: "unknown",
                            isHardwareAccelerated = vEnc?.isHardwareAccelerated ?: false,
                            startedAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                }

                is TgkResult.Failure -> {
                    lifecycleMutex.withLock {
                        failAndTeardown(outcome.error, recoverable = true)
                    }
                }
            }
        }
    }

    private fun handleAsyncPipelineError(error: TgkError) {
        engineScope.launch {
            lifecycleMutex.withLock {
                failAndTeardown(error, recoverable = error.code != "KEYSTORE_FAILURE")
            }
        }
    }

    private suspend fun failAndTeardown(
        error: TgkError,
        recoverable: Boolean,
    ): TgkResult.Failure {
        teardownPipelineLocked()
        transition(StreamLifecycleState.Error(error = error, recoverable = recoverable))
        return TgkResult.Failure(error)
    }

    private suspend fun teardownPipelineLocked() {
        reconnectJob?.cancel()
        reconnectJob = null
        sendJobs.forEach { it.cancel() }
        sendJobs = emptyList()
        videoQueue?.close()
        videoQueue = null
        audioQueue?.close()
        audioQueue = null

        // Tear down strictly upstream -> downstream so no dangling Surface references remain
        runCatching { videoCaptureSource?.stopCapture() }
        videoCaptureSource = null

        runCatching { micCapture?.stopAndRelease() }
        micCapture = null

        runCatching { internalAudioCapture?.stopAndRelease() }
        internalAudioCapture = null
        internalPcmFifo.clear()

        runCatching { compositor?.release() }
        compositor = null
        compositorInput = null

        runCatching { videoEncoder?.stopAndRelease() }
        videoEncoder = null

        runCatching { audioEncoder?.stopAndRelease() }
        audioEncoder = null

        runCatching { transport?.disconnect() }
        transport = null

        runCatching { networkObserver?.stopObserving() }
        networkObserver = null

        cachedVideoConfigPacket = null
        cachedAudioConfigPacket = null
        activeDecryptedStreamKey = null
        activeConfig = null
    }

    private fun transition(next: StreamLifecycleState) {
        val result = stateMachine.transitionTo(next)
        if (result is TgkResult.Success) {
            _lifecycleState.value = result.data
        } else if (next is StreamLifecycleState.Error || next is StreamLifecycleState.Idle) {
            _lifecycleState.value = next
        }
    }
}
