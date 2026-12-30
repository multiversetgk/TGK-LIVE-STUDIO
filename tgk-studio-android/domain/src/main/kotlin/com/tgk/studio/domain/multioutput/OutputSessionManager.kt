package com.tgk.studio.domain.multioutput

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Master capture & single-scene composition lifecycle boundary controlled by OutputSessionManager.
 * Guarantees exactly ONE master capture source and ONE scene compositor regardless of output count.
 */
interface MasterCaptureController {
    val isRunning: Boolean
    /** Observable running state of the master capture (true during live AND pre-live preview). */
    val isRunningFlow: StateFlow<Boolean>
        get() = MutableStateFlow(isRunning)
    suspend fun ensureStarted(): TgkResult<Unit>
    suspend fun stopIfUnused()

    /**
     * Hint for the master scene size used on the NEXT start (ignored while running). Lets lighter
     * setups (e.g. a single 720p output on a mid-range phone) avoid compositing a 1080p master scene.
     */
    fun setMasterSizeHint(width: Int, height: Int) {}

    /** Long side / short side of the captured screen (e.g. 20:9 phones = 2.22); 16:9 when unknown. */
    val captureAspect: Float
        get() = 16f / 9f

    /** Portrait games: the master capture is taller than wide (applies when the master starts next). */
    fun setMasterPortrait(portrait: Boolean) {}

    /** Like [setMasterPortrait] but also applies to a RUNNING screen capture (the phone was rotated mid-live). */
    fun applyOrientationLive(portrait: Boolean) { setMasterPortrait(portrait) }

    /** Latest microphone level (dBFS) of the master capture, -96 when silent or not running. */
    val micLevelDbfs: kotlinx.coroutines.flow.StateFlow<Float>
        get() = kotlinx.coroutines.flow.MutableStateFlow(-96f)

    /** Plain-language warning about audio capture (game sound blocked, Bluetooth mic quality), or null when all is fine. */
    val audioNotice: kotlinx.coroutines.flow.StateFlow<String?>
        get() = kotlinx.coroutines.flow.MutableStateFlow(null)

    /** Voice look for the mic: "OFF", "CLEAR", "STUDIO" or "LOUD" (takes effect immediately). */
    fun setVoicePreset(name: String) {}

    /** Currently active voice look name. */
    val voicePresetName: String
        get() = "OFF"

    /** Silences the microphone in the master mix (game audio keeps playing). */
    fun setMicMuted(muted: Boolean) {}

    /** Camera flash on/off; false when the active source has no flash. */
    fun setTorch(on: Boolean): Boolean = false

    /** Turns the facecam (second video source) on or off. Fails with a user message if the camera cannot start. */
    suspend fun setFacecamEnabled(enabled: Boolean): TgkResult<Unit> = TgkResult.Success(Unit)

    /** Facecam look: [rotationDegrees] clockwise (0/90/180/270) and selfie [mirror]. */
    fun setFacecamLook(rotationDegrees: Int, mirror: Boolean) {}

    /** Switches the facecam between front and back camera (restarts it if running). */
    suspend fun setFacecamFront(front: Boolean): TgkResult<Unit> = TgkResult.Success(Unit)

    /** Mic level in the master mix, 0..150 percent (100 = unchanged). */
    fun setMicVolumePercent(percent: Int) {}

    /** Game/system audio level in the master mix, 0..150 percent (100 = unchanged). */
    fun setGameVolumePercent(percent: Int) {}

    /** Silences game/system audio in the master mix (mic keeps going). */
    fun setGameMuted(muted: Boolean) {}

    /** Smart Audio Ducking: automatically lowers game audio slightly while speaking into the mic. */
    fun setAudioDuckingEnabled(on: Boolean) {}
    val audioDuckingEnabled: Boolean
        get() = false

    /** Soft blurred game background behind horizontal game boxes in 9:16 Short Lives (zero extra VRAM). */
    fun setBlurredBackgroundEnabled(on: Boolean) {}
    val blurredBackgroundEnabled: Boolean
        get() = false

    /** Remembers the source for the next start and, if capture is running, hot-swaps it. */
    suspend fun switchVideoSource(source: com.tgk.studio.domain.streaming.VideoSourceKind): TgkResult<Unit> =
        TgkResult.Success(Unit)
}

/**
 * Handle for a shared encoding pipeline (MediaCodec video + audio encoder attached to an
 * OpenGL ES surface of the single scene compositor).
 */
interface SharedEncoderPipelineHandle {
    val pipelineId: String
    val profile: OutputEncodingProfile
    val encoderName: String
    val isHardwareAccelerated: Boolean

    fun requestKeyFrame()

    /** Changes the encoder's target video bitrate while running (used for thermal / network auto-quality). */
    fun setVideoBitrateBps(bitrateBps: Int) {}

    suspend fun stopAndRelease()
}

interface EncoderPipelineFactory {
    suspend fun createAndStart(
        pipelineId: String,
        profile: OutputEncodingProfile,
        onEncodedPacket: (EncodedMediaPacket) -> Unit,
        onPipelineError: (TgkError) -> Unit,
    ): TgkResult<SharedEncoderPipelineHandle>
}

/**
 * Handle for an independent RTMP/RTMPS transport connection bound to a single output destination.
 */
interface OutputTransportHandle {
    suspend fun connect(target: ResolvedIngestTarget): TgkResult<Unit>
    suspend fun sendPacket(packet: EncodedMediaPacket): TgkResult<Int>
    suspend fun disconnect()
}

interface OutputTransportFactory {
    fun createTransport(outputId: String): OutputTransportHandle
}

interface StreamSecretDecryptor {
    fun decrypt(alias: String, encryptedPayload: String): TgkResult<String>
}

/**
 * TGK STUDIO Dynamic Multi-Output Session Manager.
 *
 * Architecture guarantees:
 * 1. One master capture source + one OpenGL ES scene composition system.
 * 2. Compatible destinations share ONE MediaCodec encoding pipeline and receive zero-duplicate
 *    fanned-out encoded packets (including cached SPS/PPS & AAC ASC headers on join/reconnect).
 * 3. Incompatible orientations/resolutions/bitrates spawn independent encoding pipelines ONLY
 *    when admitted by OutputCapacityManager within device hardware encoder limits.
 * 4. Every destination owns an independent RTMP/RTMPS transport connection and a bounded
 *    non-blocking packet queue so a slow or failed platform NEVER stalls healthy outputs.
 * 5. Full thread safety, partial-failure rollback, independent retry, live bandwidth & dropped
 *    frame telemetry, and adaptive quality suggestions.
 */
class OutputSessionManager(
    private val adapterRegistry: DestinationAdapterRegistry,
    private val profileManager: EncoderProfileManager,
    private val capacityManager: OutputCapacityManager,
    private val masterCapture: MasterCaptureController,
    private val encoderPipelineFactory: EncoderPipelineFactory,
    private val transportFactory: OutputTransportFactory,
    private val secretDecryptor: StreamSecretDecryptor,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val packetQueueCapacity: Int = DEFAULT_PACKET_QUEUE_CAPACITY,
    private val persistence: DestinationPersistence? = null,
) : MultiOutputEngine {

    private val scope = CoroutineScope(SupervisorJob() + defaultDispatcher)
    private val stateMutex = Mutex()

    private val destinations = LinkedHashMap<String, OutputDestinationConfig>()
    private val statuses = LinkedHashMap<String, OutputConnectionStatus>()
    private val telemetryMap = ConcurrentHashMap<String, OutputTelemetrySnapshot>()
    private val activePipelines = LinkedHashMap<String, ActivePipelineSlot>()
    private val activeOutputs = LinkedHashMap<String, ActiveOutputRunner>()
    private val recentWarnings = LinkedHashMap<String, AdaptiveQualitySuggestion>()
    private var landscapeSceneId: String? = null
    private var portraitSceneId: String? = null

    private val _snapshot = MutableStateFlow(MultiOutputEngineSnapshot())
    override val snapshot: StateFlow<MultiOutputEngineSnapshot> = _snapshot.asStateFlow()

    init {
        // Restore destinations saved by a previous run (stream keys stay Keystore-encrypted on disk).
        persistence?.load()?.forEach { saved ->
            if (destinations.containsKey(saved.id)) return@forEach
            val adapter = (adapterRegistry.findForConfig(saved) as? TgkResult.Success)?.data ?: return@forEach
            if (adapter.validateConfiguration(saved) is TgkResult.Failure) return@forEach
            destinations[saved.id] = saved
            statuses[saved.id] = OutputConnectionStatus.Idle
            telemetryMap[saved.id] = OutputTelemetrySnapshot(
                outputId = saved.id,
                targetBitrateBps = saved.profile.totalBitrateBps,
            )
        }
        publishSnapshotLocked()
    }

    private fun persistDestinationsLocked() {
        runCatching { persistence?.save(destinations.values.toList()) }
    }

    override suspend fun addDestination(
        config: OutputDestinationConfig,
    ): TgkResult<OutputDestinationConfig> = stateMutex.withLock {
        if (config.id.isBlank()) {
            return@withLock TgkResult.Failure(
                TgkError.Validation(
                    code = "BLANK_DESTINATION_ID",
                    userMessage = "Destination ID must not be blank.",
                    field = "id",
                ),
            )
        }
        if (destinations.containsKey(config.id)) {
            return@withLock TgkResult.Failure(
                TgkError.Validation(
                    code = "DUPLICATE_DESTINATION_ID",
                    userMessage = "Destination '${config.id}' already exists.",
                    field = "id",
                ),
            )
        }

        val profileValidation = config.profile.validate()
        if (profileValidation is TgkResult.Failure) return@withLock profileValidation

        val adapter = when (val found = adapterRegistry.findForConfig(config)) {
            is TgkResult.Failure -> return@withLock found
            is TgkResult.Success -> found.data
        }

        val adapterCheck = adapter.validateConfiguration(config)
        if (adapterCheck is TgkResult.Failure) return@withLock adapterCheck

        destinations[config.id] = config
        persistDestinationsLocked()
        statuses[config.id] = OutputConnectionStatus.Idle
        telemetryMap[config.id] = OutputTelemetrySnapshot(
            outputId = config.id,
            targetBitrateBps = config.profile.totalBitrateBps,
        )
        publishSnapshotLocked()
        TgkResult.Success(config)
    }

    override suspend fun removeDestination(outputId: String): TgkResult<Unit> = stateMutex.withLock {
        if (!destinations.containsKey(outputId)) {
            return@withLock TgkResult.Failure(
                TgkError.Validation(
                    code = "DESTINATION_NOT_FOUND",
                    userMessage = "Output destination '$outputId' does not exist.",
                    field = "outputId",
                ),
            )
        }
        stopOutputLocked(outputId, reason = "destination_removed")
        destinations.remove(outputId)
        persistDestinationsLocked()
        statuses.remove(outputId)
        telemetryMap.remove(outputId)
        recentWarnings.keys.removeAll { it.contains(outputId) }
        publishSnapshotLocked()
        TgkResult.Success(Unit)
    }

    override suspend fun updateDestinationProfile(
        outputId: String,
        profile: OutputEncodingProfile,
    ): TgkResult<OutputDestinationConfig> = stateMutex.withLock {
        val current = destinations[outputId]
            ?: return@withLock TgkResult.Failure(
                TgkError.Validation(
                    code = "DESTINATION_NOT_FOUND",
                    userMessage = "Output destination '$outputId' does not exist.",
                    field = "outputId",
                ),
            )

        val profileValidation = profile.validate()
        if (profileValidation is TgkResult.Failure) return@withLock profileValidation

        val updated = current.copy(profile = profile)
        val adapter = when (val found = adapterRegistry.findForConfig(updated)) {
            is TgkResult.Failure -> return@withLock found
            is TgkResult.Success -> found.data
        }
        val adapterCheck = adapter.validateConfiguration(updated)
        if (adapterCheck is TgkResult.Failure) return@withLock adapterCheck

        val wasActive = activeOutputs.containsKey(outputId)
        destinations[outputId] = updated
        persistDestinationsLocked()
        telemetryMap[outputId] = (telemetryMap[outputId] ?: OutputTelemetrySnapshot(outputId))
            .copy(targetBitrateBps = profile.totalBitrateBps)

        if (wasActive && !profileManager.areCompatible(current.profile, profile)) {
            // Rebind output cleanly to a compatible shared pipeline (or new pipeline if capacity allows)
            stopOutputLocked(outputId, reason = "profile_updated")
            val restartResult = startOutputLocked(outputId)
            if (restartResult is TgkResult.Failure) {
                publishSnapshotLocked()
                return@withLock restartResult
            }
        }

        publishSnapshotLocked()
        TgkResult.Success(updated)
    }

    override suspend fun setDestinationSelected(
        outputId: String,
        selected: Boolean,
    ): TgkResult<Unit> = stateMutex.withLock {
        val current = destinations[outputId]
            ?: return@withLock TgkResult.Failure(
                TgkError.Validation(
                    code = "DESTINATION_NOT_FOUND",
                    userMessage = "Output destination '$outputId' does not exist.",
                    field = "outputId",
                ),
            )
        destinations[outputId] = current.copy(selectedForBatchStart = selected)
        persistDestinationsLocked()
        publishSnapshotLocked()
        TgkResult.Success(Unit)
    }

    override suspend fun startOutput(outputId: String): TgkResult<Unit> = stateMutex.withLock {
        val res = startOutputLocked(outputId)
        publishSnapshotLocked()
        res
    }

    override suspend fun stopOutput(outputId: String, reason: String): TgkResult<Unit> =
        stateMutex.withLock {
            if (!destinations.containsKey(outputId)) {
                return@withLock TgkResult.Failure(
                    TgkError.Validation(
                        code = "DESTINATION_NOT_FOUND",
                        userMessage = "Output destination '$outputId' does not exist.",
                        field = "outputId",
                    ),
                )
            }
            stopOutputLocked(outputId, reason)
            publishSnapshotLocked()
            TgkResult.Success(Unit)
        }

    override suspend fun startAllSelected(): Map<String, TgkResult<Unit>> = stateMutex.withLock {
        val selectedIds = destinations.values
            .filter { it.selectedForBatchStart }
            .map { it.id }

        val results = LinkedHashMap<String, TgkResult<Unit>>()
        for (id in selectedIds) {
            results[id] = startOutputLocked(id)
        }
        publishSnapshotLocked()
        results
    }

    override suspend fun stopAllOutputs(reason: String): TgkResult<Unit> = stateMutex.withLock {
        val ids = activeOutputs.keys.toList()
        for (id in ids) {
            stopOutputLocked(id, reason)
        }
        // Defensively release any orphaned pipelines
        for (slot in activePipelines.values.toList()) {
            runCatching { slot.handle.stopAndRelease() }
        }
        activePipelines.clear()
        masterCapture.stopIfUnused()
        publishSnapshotLocked()
        TgkResult.Success(Unit)
    }

    override suspend fun retryFailedOutput(outputId: String): TgkResult<Unit> = stateMutex.withLock {
        val currentStatus = statuses[outputId]
        if (currentStatus !is OutputConnectionStatus.Failed &&
            currentStatus !is OutputConnectionStatus.Idle &&
            currentStatus !is OutputConnectionStatus.Ended
        ) {
            return@withLock TgkResult.Failure(
                TgkError.Validation(
                    code = "OUTPUT_NOT_FAILED",
                    userMessage = "Output '$outputId' is not in a failed, ended, or disconnected state.",
                    field = "outputId",
                ),
            )
        }
        val res = startOutputLocked(outputId)
        publishSnapshotLocked()
        res
    }

    override suspend fun selectVideoSource(
        source: com.tgk.studio.domain.streaming.VideoSourceKind,
    ): TgkResult<Unit> = masterCapture.switchVideoSource(source)

    override suspend fun assignOrientationScenes(
        landscapeSceneId: String?,
        portraitSceneId: String?,
    ) = stateMutex.withLock {
        this.landscapeSceneId = landscapeSceneId
        this.portraitSceneId = portraitSceneId
        publishSnapshotLocked()
    }

    override suspend fun applyAdaptiveSuggestion(
        suggestion: AdaptiveQualitySuggestion,
    ): TgkResult<Unit> {
        val targetId = suggestion.targetOutputId
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "SUGGESTION_NOT_ACTIONABLE",
                    userMessage = "Adaptive suggestion has no target output to update.",
                    field = "targetOutputId",
                ),
            )
        val recommended = suggestion.recommendedProfile
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "SUGGESTION_NO_PROFILE",
                    userMessage = "Adaptive suggestion has no recommended profile.",
                    field = "recommendedProfile",
                ),
            )

        return when (val updated = updateDestinationProfile(targetId, recommended)) {
            is TgkResult.Failure -> updated
            is TgkResult.Success -> {
                stateMutex.withLock {
                    recentWarnings.remove(suggestion.id)
                    publishSnapshotLocked()
                }
                TgkResult.Success(Unit)
            }
        }
    }

    override suspend fun release() {
        stopAllOutputs(reason = "engine_release")
        scope.cancel()
    }

    @Volatile private var requestedScalePercent = 100
    @Volatile private var protectionCapPercent = 100

    override suspend fun setLiveBitrateScalePercent(percent: Int) {
        requestedScalePercent = percent.coerceIn(20, 100)
        applyBitrateScale()
    }

    override suspend fun setProtectionBitrateCapPercent(percent: Int) {
        protectionCapPercent = percent.coerceIn(20, 100)
        applyBitrateScale()
    }

    private suspend fun applyBitrateScale() {
        val scale = minOf(requestedScalePercent, protectionCapPercent)
        stateMutex.withLock {
            for (slot in activePipelines.values) {
                val target = (slot.profile.videoBitrateBps.toLong() * scale / 100L).toInt().coerceAtLeast(300_000)
                runCatching { slot.handle.setVideoBitrateBps(target) }
            }
        }
    }

    /**
     * Exposed for deterministic telemetry inspection & stress tests.
     */
    fun activePipelineCount(): Int = activePipelines.size

    fun activeOutputCount(): Int = activeOutputs.size

    private suspend fun startOutputLocked(outputId: String): TgkResult<Unit> {
        val config = destinations[outputId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "DESTINATION_NOT_FOUND",
                    userMessage = "Output destination '$outputId' does not exist.",
                    field = "outputId",
                ),
            )

        if (activeOutputs.containsKey(outputId)) {
            return TgkResult.Success(Unit)
        }

        // 1. Validate adapter & decrypt stream key via Android Keystore (never logged)
        val adapter = when (val found = adapterRegistry.findForConfig(config)) {
            is TgkResult.Failure -> return markOutputFailedLocked(outputId, found.error, canRetry = false)
            is TgkResult.Success -> found.data
        }

        val plainKey = when (
            val dec = secretDecryptor.decrypt(config.keystoreSecretAlias, config.encryptedStreamKey)
        ) {
            is TgkResult.Failure -> return markOutputFailedLocked(outputId, dec.error, canRetry = false)
            is TgkResult.Success -> dec.data
        }

        val resolvedTarget = when (val targetRes = adapter.resolveIngestTarget(config, plainKey)) {
            is TgkResult.Failure -> return markOutputFailedLocked(outputId, targetRes.error, canRetry = false)
            is TgkResult.Success -> targetRes.data
        }

        // 2. OutputCapacityManager admission check — enforces hardware encoder & thermal limits
        val currentPipelineInfos = activePipelines.values.map { it.toInfo() }
        val activeDestList = activeOutputs.keys.mapNotNull { destinations[it] }
        val admission = capacityManager.evaluateAdmission(
            destination = config,
            activePipelines = currentPipelineInfos,
            activeDestinations = activeDestList,
        )
        admission.warnings.forEach { recentWarnings[it.id] = it }

        if (!admission.admitted) {
            val error = admission.rejectionError ?: TgkError.Hardware(
                code = "CAPACITY_REJECTED",
                userMessage = "Unable to start output due to device hardware limits.",
            )
            return markOutputFailedLocked(outputId, error, canRetry = true)
        }

        // 3. Ensure ONE master capture source + scene compositor is active.
        // Master height = tallest selected output (capped at 1080p) so a lone 720p stream is not composed at 1080p.
        if (!masterCapture.isRunning) {
            val wanted = destinations.values.filter { it.selectedForBatchStart || it.id == outputId }
                .maxOfOrNull { it.profile.resolution.height } ?: config.profile.resolution.height
            val h = wanted.coerceIn(720, 1080).let { it - (it % 2) }
            masterCapture.setMasterSizeHint(h * 16 / 9 / 2 * 2, h)
        }
        val captureResult = masterCapture.ensureStarted()
        if (captureResult is TgkResult.Failure) {
            return markOutputFailedLocked(outputId, captureResult.error, canRetry = true)
        }

        statuses[outputId] = OutputConnectionStatus.Starting(admission.targetPipelineId)

        // 4. Reuse existing compatible SharedEncoderPipeline OR allocate a new one
        var createdNewPipeline = false
        val pipelineSlot = if (!admission.requiresNewEncoder) {
            activePipelines[admission.targetPipelineId]
                ?: activePipelines.values.firstOrNull {
                    profileManager.areCompatible(it.profile, config.profile)
                }
        } else {
            null
        } ?: run {
            val newPipelineId = admission.targetPipelineId
            val created = encoderPipelineFactory.createAndStart(
                pipelineId = newPipelineId,
                profile = config.profile,
                onEncodedPacket = { packet -> dispatchEncodedPacket(newPipelineId, packet) },
                onPipelineError = { error -> handlePipelineHardwareError(newPipelineId, error) },
            )
            when (created) {
                is TgkResult.Failure -> {
                    cleanupMasterCaptureIfEmptyLocked()
                    return markOutputFailedLocked(outputId, created.error, canRetry = true)
                }

                is TgkResult.Success -> {
                    createdNewPipeline = true
                    ActivePipelineSlot(
                        pipelineId = newPipelineId,
                        profile = config.profile,
                        handle = created.data,
                    ).also { activePipelines[newPipelineId] = it }
                }
            }
        }

        // 5. Connect independent RTMP/RTMPS transport (NEVER fakes success)
        statuses[outputId] = OutputConnectionStatus.Connecting(
            endpointHost = resolvedTarget.host,
            attempt = 1,
            sharedPipelineId = pipelineSlot.pipelineId,
        )

        val transport = transportFactory.createTransport(outputId)
        val connectRes = transport.connect(resolvedTarget)
        if (connectRes is TgkResult.Failure) {
            runCatching { transport.disconnect() }
            if (createdNewPipeline && pipelineSlot.subscribers.isEmpty()) {
                activePipelines.remove(pipelineSlot.pipelineId)
                runCatching { pipelineSlot.handle.stopAndRelease() }
            }
            cleanupMasterCaptureIfEmptyLocked()
            return markOutputFailedLocked(outputId, connectRes.error, canRetry = true)
        }

        // 6. Register isolated packet consumer & subscribe to shared encoder fan-out
        val runner = ActiveOutputRunner(
            outputId = outputId,
            pipelineId = pipelineSlot.pipelineId,
            target = resolvedTarget,
            config = config,
            transport = transport,
            queue = Channel(capacity = packetQueueCapacity),
        )
        runner.awaitingKeyFrame.set(pipelineSlot.cachedVideoConfig != null)
        pipelineSlot.subscribers[outputId] = runner
        activeOutputs[outputId] = runner

        // Replay cached SPS/PPS and AAC ASC headers so late-joining subscribers decode immediately
        pipelineSlot.cachedVideoConfig?.let { runner.enqueue(it) }
        pipelineSlot.cachedAudioConfig?.let { runner.enqueue(it) }

        startOutputSenderJob(runner, pipelineSlot)
        pipelineSlot.handle.requestKeyFrame()

        val startedAt = clockEpochMs()
        telemetryMap[outputId] = OutputTelemetrySnapshot(
            outputId = outputId,
            sharedPipelineId = pipelineSlot.pipelineId,
            encoderName = pipelineSlot.handle.encoderName,
            isHardwareAccelerated = pipelineSlot.handle.isHardwareAccelerated,
            targetBitrateBps = config.profile.totalBitrateBps,
            lastPacketAtEpochMs = startedAt,
        )
        statuses[outputId] = OutputConnectionStatus.Live(
            endpointHost = resolvedTarget.host,
            sharedPipelineId = pipelineSlot.pipelineId,
            encoderName = pipelineSlot.handle.encoderName,
            isHardwareAccelerated = pipelineSlot.handle.isHardwareAccelerated,
            startedAtEpochMs = startedAt,
        )

        return TgkResult.Success(Unit)
    }

    private fun startOutputSenderJob(
        runner: ActiveOutputRunner,
        pipelineSlot: ActivePipelineSlot,
    ) {
        runner.senderJob = scope.launch(ioDispatcher) {
            var windowBytes = 0L
            var windowStartMs = clockEpochMs()

            for (packet in runner.queue) {
                if (!runner.active.get()) break

                when (val sent = runner.transport.sendPacket(packet)) {
                    is TgkResult.Success -> {
                        val now = clockEpochMs()
                        windowBytes += sent.data.toLong()
                        val elapsedMs = (now - windowStartMs).coerceAtLeast(1L)
                        val measuredBps = if (elapsedMs >= BANDWIDTH_WINDOW_MS) {
                            val bps = (windowBytes * 8_000L) / elapsedMs
                            windowBytes = 0L
                            windowStartMs = now
                            bps
                        } else {
                            (windowBytes * 8_000L) / elapsedMs
                        }

                        telemetryMap.compute(runner.outputId) { _, existing ->
                            val base = existing ?: OutputTelemetrySnapshot(runner.outputId)
                            base.copy(
                                sharedPipelineId = pipelineSlot.pipelineId,
                                encoderName = pipelineSlot.handle.encoderName,
                                isHardwareAccelerated = pipelineSlot.handle.isHardwareAccelerated,
                                framesSent = base.framesSent + 1L,
                                videoPacketsSent = base.videoPacketsSent +
                                    if (packet.mediaType == PacketMediaType.VIDEO_AVC && !packet.isCodecConfig) 1L else 0L,
                                audioPacketsSent = base.audioPacketsSent +
                                    if (packet.mediaType == PacketMediaType.AUDIO_AAC && !packet.isCodecConfig) 1L else 0L,
                                totalBytesSent = base.totalBytesSent + sent.data.toLong(),
                                currentBandwidthBps = measuredBps,
                                lastPacketAtEpochMs = now,
                            )
                        }
                    }

                    is TgkResult.Failure -> {
                        recordDroppedFrame(runner.outputId)
                        val recovered = attemptIsolatedReconnect(runner, pipelineSlot, sent.error)
                        if (!recovered) {
                            // Isolate failure to THIS output only — sibling outputs stay Live
                            stateMutex.withLock {
                                detachAndFailOutputLocked(runner.outputId, sent.error)
                                publishSnapshotLocked()
                            }
                            break
                        }
                    }
                }
            }
        }
    }

    private suspend fun attemptIsolatedReconnect(
        runner: ActiveOutputRunner,
        pipelineSlot: ActivePipelineSlot,
        triggerError: TgkError,
    ): Boolean {
        val policy = runner.config.reconnectPolicy
        runCatching { runner.transport.disconnect() }

        for (attempt in 1..policy.maxAttempts) {
            if (!runner.active.get()) return false
            val delayMs = policy.delayForAttempt(attempt)
            stateMutex.withLock {
                if (!activeOutputs.containsKey(runner.outputId)) return false
                statuses[runner.outputId] = OutputConnectionStatus.Reconnecting(
                    endpointHost = runner.target.host,
                    sharedPipelineId = pipelineSlot.pipelineId,
                    attempt = attempt,
                    maxAttempts = policy.maxAttempts,
                    nextRetryDelayMs = delayMs,
                    reason = triggerError.userMessage,
                )
                publishSnapshotLocked()
            }

            if (delayMs > 0L) delay(delayMs)
            if (!runner.active.get()) return false

            val res = runner.transport.connect(runner.target)
            if (res is TgkResult.Success) {
                pipelineSlot.cachedVideoConfig?.let { runner.transport.sendPacket(it) }
                pipelineSlot.cachedAudioConfig?.let { runner.transport.sendPacket(it) }
                pipelineSlot.handle.requestKeyFrame()

                stateMutex.withLock {
                    if (activeOutputs.containsKey(runner.outputId)) {
                        statuses[runner.outputId] = OutputConnectionStatus.Live(
                            endpointHost = runner.target.host,
                            sharedPipelineId = pipelineSlot.pipelineId,
                            encoderName = pipelineSlot.handle.encoderName,
                            isHardwareAccelerated = pipelineSlot.handle.isHardwareAccelerated,
                            startedAtEpochMs = clockEpochMs(),
                        )
                        publishSnapshotLocked()
                    }
                }
                return true
            }
        }
        return false
    }

    /**
     * Zero-duplicate encoded packet fan-out.
     * Runs on the encoder callback path: NEVER blocks on slow transports.
     * If a subscriber's bounded queue is full, drops the frame ONLY for that subscriber
     * and increments its per-output dropped frame counter.
     */
    private fun dispatchEncodedPacket(pipelineId: String, packet: EncodedMediaPacket) {
        val slot = activePipelines[pipelineId] ?: return

        if (packet.isCodecConfig) {
            when (packet.mediaType) {
                PacketMediaType.VIDEO_AVC -> slot.cachedVideoConfig = packet
                PacketMediaType.AUDIO_AAC -> slot.cachedAudioConfig = packet
            }
        }

        var anyDrop = false
        for (runner in slot.subscribers.values) {
            if (!runner.active.get()) continue
            if (runner.awaitingKeyFrame.get() && packet.mediaType == PacketMediaType.VIDEO_AVC && !packet.isCodecConfig) {
                if (!packet.isKeyFrame) continue
                runner.awaitingKeyFrame.set(false)
            }
            val accepted = runner.enqueue(packet)
            if (!accepted) {
                anyDrop = true
                recordDroppedFrame(runner.outputId)
                // A dropped video frame breaks the delta chain: skip delta frames for this output until the next
                // keyframe (clean picture instead of garbage) and ask the encoder for one right away.
                if (packet.mediaType == PacketMediaType.VIDEO_AVC && !packet.isCodecConfig &&
                    runner.awaitingKeyFrame.compareAndSet(false, true)
                ) {
                    runCatching { slot.handle.requestKeyFrame() }
                }
            }
        }

        if (anyDrop) {
            val now = clockEpochMs()
            val prev = slot.lastTelemetryRefreshMs.get()
            if (now - prev >= TELEMETRY_REFRESH_THROTTLE_MS &&
                slot.lastTelemetryRefreshMs.compareAndSet(prev, now)
            ) {
                scope.launch {
                    stateMutex.withLock { publishSnapshotLocked() }
                }
            }
        }
    }

    private fun recordDroppedFrame(outputId: String) {
        telemetryMap.compute(outputId) { _, existing ->
            val base = existing ?: OutputTelemetrySnapshot(outputId)
            base.copy(droppedFrames = base.droppedFrames + 1L)
        }
    }

    private fun handlePipelineHardwareError(pipelineId: String, error: TgkError) {
        scope.launch {
            stateMutex.withLock {
                val slot = activePipelines.remove(pipelineId) ?: return@withLock
                val affectedIds = slot.subscribers.keys.toList()
                for (outputId in affectedIds) {
                    val runner = activeOutputs.remove(outputId)
                    runner?.shutdown()
                    markOutputFailedLocked(outputId, error, canRetry = true)
                }
                runCatching { slot.handle.stopAndRelease() }
                cleanupMasterCaptureIfEmptyLocked()
                publishSnapshotLocked()
            }
        }
    }

    private suspend fun stopOutputLocked(outputId: String, reason: String) {
        val runner = activeOutputs.remove(outputId)
        if (runner == null) {
            if (destinations.containsKey(outputId)) {
                statuses[outputId] = OutputConnectionStatus.Idle
            }
            return
        }

        statuses[outputId] = OutputConnectionStatus.Stopping
        runner.shutdown()

        val slot = activePipelines[runner.pipelineId]
        if (slot != null) {
            slot.subscribers.remove(outputId)
            if (slot.subscribers.isEmpty()) {
                activePipelines.remove(slot.pipelineId)
                runCatching { slot.handle.stopAndRelease() }
            }
        }

        cleanupMasterCaptureIfEmptyLocked()
        statuses[outputId] = OutputConnectionStatus.Ended(
            endedAtEpochMs = clockEpochMs(),
            reason = reason,
        )
        telemetryMap.computeIfPresent(outputId) { _, existing ->
            existing.copy(
                sharedPipelineId = null,
                currentBandwidthBps = 0L,
            )
        }
    }

    private suspend fun detachAndFailOutputLocked(outputId: String, error: TgkError) {
        val runner = activeOutputs.remove(outputId)
        runner?.shutdown()

        if (runner != null) {
            val slot = activePipelines[runner.pipelineId]
            if (slot != null) {
                slot.subscribers.remove(outputId)
                if (slot.subscribers.isEmpty()) {
                    activePipelines.remove(slot.pipelineId)
                    runCatching { slot.handle.stopAndRelease() }
                }
            }
        }
        cleanupMasterCaptureIfEmptyLocked()
        markOutputFailedLocked(outputId, error, canRetry = true)
    }

    private suspend fun cleanupMasterCaptureIfEmptyLocked() {
        if (activeOutputs.isEmpty() && activePipelines.isEmpty()) {
            masterCapture.stopIfUnused()
        }
    }

    private fun markOutputFailedLocked(
        outputId: String,
        error: TgkError,
        canRetry: Boolean,
    ): TgkResult.Failure {
        val previousFailures = (statuses[outputId] as? OutputConnectionStatus.Failed)
            ?.consecutiveFailures ?: 0
        statuses[outputId] = OutputConnectionStatus.Failed(
            error = error,
            canRetry = canRetry,
            consecutiveFailures = previousFailures + 1,
        )
        return TgkResult.Failure(error)
    }

    private fun publishSnapshotLocked() {
        val pipelineInfos = activePipelines.values.map { it.toInfo() }
        val activeDestList = activeOutputs.keys.mapNotNull { destinations[it] }
        val telemetryCopy = telemetryMap.toMap()

        val capacity = capacityManager.buildCapacitySnapshot(
            activePipelines = pipelineInfos,
            activeDestinations = activeDestList,
            telemetry = telemetryCopy,
        )
        val suggestions = capacityManager.generateAdaptiveSuggestions(
            destinations = destinations.values,
            activePipelines = pipelineInfos,
            telemetry = telemetryCopy,
            extraWarnings = recentWarnings.values,
        )

        _snapshot.value = MultiOutputEngineSnapshot(
            isMasterCaptureActive = masterCapture.isRunning,
            landscapeSceneId = landscapeSceneId,
            portraitSceneId = portraitSceneId,
            destinations = destinations.values.toList(),
            statuses = statuses.toMap(),
            telemetry = telemetryCopy,
            activePipelines = pipelineInfos,
            capacity = capacity,
            suggestions = suggestions,
        )
    }

    private class ActivePipelineSlot(
        val pipelineId: String,
        val profile: OutputEncodingProfile,
        val handle: SharedEncoderPipelineHandle,
    ) {
        val subscribers = ConcurrentHashMap<String, ActiveOutputRunner>()
        @Volatile var cachedVideoConfig: EncodedMediaPacket? = null
        @Volatile var cachedAudioConfig: EncodedMediaPacket? = null
        val lastTelemetryRefreshMs = AtomicLong(0L)

        fun toInfo(): SharedEncoderPipelineInfo = SharedEncoderPipelineInfo(
            pipelineId = pipelineId,
            profile = profile,
            encoderName = handle.encoderName,
            isHardwareAccelerated = handle.isHardwareAccelerated,
            subscriberOutputIds = subscribers.keys.toSet(),
        )
    }

    private class ActiveOutputRunner(
        val outputId: String,
        val pipelineId: String,
        val target: ResolvedIngestTarget,
        val config: OutputDestinationConfig,
        val transport: OutputTransportHandle,
        val queue: Channel<EncodedMediaPacket>,
    ) {
        val active = AtomicBoolean(true)
        var senderJob: Job? = null

        /**
         * A channel that joins an already-running shared encoder must not start on a delta frame:
         * the platform would show a blank/garbled picture until the next keyframe. Video frames are
         * held back until the first keyframe after joining.
         */
        val awaitingKeyFrame = AtomicBoolean(false)

        fun enqueue(packet: EncodedMediaPacket): Boolean {
            if (!active.get()) return false
            return queue.trySend(packet).isSuccess
        }

        suspend fun shutdown() {
            if (!active.compareAndSet(true, false)) return
            queue.close()
            senderJob?.cancel()
            senderJob = null
            runCatching { transport.disconnect() }
        }
    }

    private companion object {
        // Keep queue tight (~1.5s at 30fps) so slow networks drop stale frames instead of building multi-second delay.
        const val DEFAULT_PACKET_QUEUE_CAPACITY = 45
        const val BANDWIDTH_WINDOW_MS = 1_000L
        const val TELEMETRY_REFRESH_THROTTLE_MS = 500L
    }
}
