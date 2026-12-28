package com.tgk.studio.engine

import com.tgk.studio.core.i18n.TgkI18n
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
import com.tgk.studio.core.media.capture.FacecamCameraFeeder
import com.tgk.studio.core.media.capture.MediaProjectionCaptureSource
import com.tgk.studio.core.media.capture.VideoCaptureSource
import com.tgk.studio.core.media.codec.AndroidEncoderPipelineFactory
import com.tgk.studio.core.media.gl.MultiTargetGlEsSceneCompositor
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.MasterCaptureController
import com.tgk.studio.domain.streaming.AudioCaptureSelection
import com.tgk.studio.domain.streaming.BroadcastTargetSpec
import com.tgk.studio.domain.streaming.StreamSessionConfig
import com.tgk.studio.domain.streaming.VideoEncodeRequest
import com.tgk.studio.domain.streaming.VideoSourceKind
import com.tgk.studio.permissions.StudioPermissionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single master capture & audio mixing controller feeding TGK STUDIO's
 * MultiTargetGlEsSceneCompositor and all active SharedEncoderPipelines.
 *
 * Guarantees ONE master video capture source (CameraX or MediaProjection),
 * ONE OpenGL ES scene composition context, and ONE master PCM audio mixer
 * regardless of how many simultaneous YouTube, Facebook Live, or Custom RTMP
 * destinations are active.
 */
@Singleton
class AndroidMultiOutputMasterCapture @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val permissionManager: StudioPermissionManager,
    private val sceneCompositor: MultiTargetGlEsSceneCompositor,
    private val encoderPipelineFactory: AndroidEncoderPipelineFactory,
    private val overlayService: com.tgk.studio.domain.studio.StudioOverlayService,
    private val webOverlayRenderer: WebOverlayRenderer,
    private val interactionManager: com.tgk.studio.domain.interaction.VtuberAndInteractionManager,
) : MasterCaptureController {

    private val _micLevelDbfs = kotlinx.coroutines.flow.MutableStateFlow(-96f)
    override val micLevelDbfs: kotlinx.coroutines.flow.StateFlow<Float> = _micLevelDbfs

    private val _audioNotice = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    override val audioNotice: kotlinx.coroutines.flow.StateFlow<String?> = _audioNotice
    private val internalSilence = com.tgk.studio.domain.audio.InternalAudioSilenceMonitor(minSustainedSilenceMs = 8_000L)
    @Volatile private var gameAudioNotice: String? = null
    @Volatile private var bluetoothNotice: String? = null

    private fun publishAudioNotice() {
        _audioNotice.value = listOfNotNull(gameAudioNotice, bluetoothNotice).joinToString("\n").ifBlank { null }
    }

    /** Looks at the chosen microphone: a Bluetooth call-profile (SCO) mic lowers audio quality on most phones. */
    private fun checkBluetoothMic(preferredMicDeviceId: Int?) {
        val am = context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
        val micId = preferredMicDeviceId
        val micIsSco = am != null && micId != null && am.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS)
            .any { it.id == micId && it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
        @Suppress("DEPRECATION")
        val scoOn = am?.isBluetoothScoOn == true
        val (level, _) = com.tgk.studio.domain.audio.BluetoothRoutingSafetyAdvisor.evaluate(
            routingMode = if (micIsSco) com.tgk.studio.domain.audio.AudioRoutingMode.BLUETOOTH_SCO_VOICE else com.tgk.studio.domain.audio.AudioRoutingMode.STANDARD_STUDIO,
            bluetoothScoConnected = scoOn,
            bluetoothA2dpConnected = false,
        )
        bluetoothNotice = if (level == com.tgk.studio.domain.audio.BluetoothVoiceDegradationLevel.HFP_SCO_LOW_QUALITY_WARNING) {
            TgkI18n.t("Bluetooth mic is in call mode: sound quality may be low. Use a wired or USB-C mic for better audio.", "Bluetooth mic call-mode me hai: awaaz ki quality kam ho sakti hai. Behtar awaaz ke liye wired ya USB-C mic use karo.")
        } else null
        publishAudioNotice()
    }
    @Volatile private var micMuted = false
    private var overlayJob: kotlinx.coroutines.Job? = null

    @Volatile private var micGainDb = 0f
    @Volatile private var voicePreset: com.tgk.studio.core.audio.VoicePreset = com.tgk.studio.core.audio.VoicePreset.CLEAR

    override fun setVoicePreset(name: String) {
        voicePreset = com.tgk.studio.core.audio.VoicePreset.fromName(name)
    }

    override val voicePresetName: String
        get() = voicePreset.name
    @Volatile private var gameGainDb = 0f
    @Volatile private var gameMuted = false
    private val prefs by lazy { context.getSharedPreferences("tgk_live_prefs", Context.MODE_PRIVATE) }
    @Volatile private var duckingEnabled = false
    @Volatile private var duckingLastVoiceMs = 0L
    @Volatile private var duckGainDb = 0f

    override fun setAudioDuckingEnabled(on: Boolean) {
        duckingEnabled = on
        if (!on) duckGainDb = 0f
        prefs.edit().putBoolean("audio_ducking", on).apply()
    }

    override val audioDuckingEnabled: Boolean
        get() = duckingEnabled

    override fun setBlurredBackgroundEnabled(on: Boolean) {
        sceneCompositor.setBlurredBackgroundEnabled(on)
        prefs.edit().putBoolean("blur_bg_9_16", on).apply()
    }

    override val blurredBackgroundEnabled: Boolean
        get() = sceneCompositor.isBlurredBackgroundEnabled

    private fun percentToDb(percent: Int): Float {
        val p = percent.coerceIn(0, 150)
        return if (p == 0) -96f else (20.0 * kotlin.math.log10(p / 100.0)).toFloat()
    }

    override fun setMicVolumePercent(percent: Int) {
        micGainDb = percentToDb(percent)
    }

    override fun setGameVolumePercent(percent: Int) {
        gameGainDb = percentToDb(percent)
    }

    override fun setGameMuted(muted: Boolean) {
        gameMuted = muted
    }

    override fun setTorch(on: Boolean): Boolean = videoCaptureSource?.setTorch(on) ?: false

    override fun setMicMuted(muted: Boolean) {
        micMuted = muted
        if (muted) _micLevelDbfs.value = -96f
    }

    // ---- Facecam (second camera drawn as an overlay layer) ----
    private val facecamFeeder by lazy { FacecamCameraFeeder(context) }
    @Volatile private var facecamWanted = false
    @Volatile private var facecamFrontLens = true
    @Volatile private var facecamRotation = 0
    @Volatile private var facecamMirror = true

    override suspend fun setFacecamEnabled(enabled: Boolean): TgkResult<Unit> = captureMutex.withLock {
        if (enabled && androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.CAMERA,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            permissionManager.requestRuntimePermissions(listOf(android.Manifest.permission.CAMERA))
            return@withLock TgkResult.Failure(
                TgkError.Authentication(
                    code = "CAMERA_PERMISSION_DENIED",
                    userMessage = TgkI18n.t("Allow the camera permission, then turn Facecam on again.", "Camera permission allow karo, phir Facecam dobara ON karo."),
                ),
            )
        }
        facecamWanted = enabled
        if (!enabled) {
            stopFacecamLocked()
            return@withLock TgkResult.Success(Unit)
        }
        // Scene not running yet: it will start together with the master scene.
        if (!runningFlag.get()) return@withLock TgkResult.Success(Unit)
        startFacecamLocked()
    }

    override fun setFacecamLook(rotationDegrees: Int, mirror: Boolean) {
        facecamRotation = rotationDegrees
        facecamMirror = mirror
        sceneCompositor.setFacecamLook(rotationDegrees, mirror)
    }

    override suspend fun setFacecamFront(front: Boolean): TgkResult<Unit> = captureMutex.withLock {
        facecamFrontLens = front
        // Selfie cam is mirrored by default; the rear camera is not.
        facecamMirror = front
        if (!facecamWanted || !runningFlag.get()) return@withLock TgkResult.Success(Unit)
        startFacecamLocked()
    }

    private suspend fun startFacecamLocked(): TgkResult<Unit> {
        facecamFeeder.stop()
        val surface = sceneCompositor.enableFacecam(
            rotationDegrees = facecamRotation,
            mirror = facecamMirror,
        ) ?: return TgkResult.Failure(
            TgkError.Hardware(code = "FACECAM_NO_SCENE", userMessage = TgkI18n.t("Start the preview or live first to use Facecam.", "Facecam ke liye pehle preview/live shuru karo.")),
        )
        val res = facecamFeeder.start(surface, facecamFrontLens) { w, h -> sceneCompositor.setFacecamBufferSize(w, h) }
        if (res is TgkResult.Failure) {
            sceneCompositor.disableFacecam()
        }
        return res
    }

    private fun stopFacecamLocked() {
        facecamFeeder.stop()
        sceneCompositor.disableFacecam()
    }

    /** Pushes the user's overlay layers (text, logo, ...) into the GL scene so they appear in the stream. */
    private fun startOverlaySync() {
        duckingEnabled = prefs.getBoolean("audio_ducking", false)
        sceneCompositor.setBlurredBackgroundEnabled(prefs.getBoolean("blur_bg_9_16", true))
        sceneCompositor.setPrivacySlateBitmapProvider { portrait ->
            val resId = if (portrait) {
                com.tgk.studio.core.ui.R.drawable.tgk_brb_slate_9x16
            } else {
                com.tgk.studio.core.ui.R.drawable.tgk_brb_slate_16x9
            }
            android.graphics.BitmapFactory.decodeResource(context.resources, resId)
        }
        overlayJob?.cancel()
        overlayJob = scope.launch {
            val logoPath = OverlayMapping.ensureBrandLogo(context)
            webOverlayRenderer.start()
            kotlinx.coroutines.flow.combine(
                overlayService.layouts,
                webOverlayRenderer.snapshots,
                interactionManager.state.map { it.effects.stickers to it.effects.textTemplate }.distinctUntilChanged(),
            ) { layouts, web, _ ->
                layouts to web
            }.collect { (layouts, web) ->
                val effects = interactionManager.state.value.effects
                webOverlayRenderer.sync(layouts.landscape, layouts.portrait)
                val wide = OverlayMapping.toCreatorLayers(layouts.landscape, logoPath, web)
                val tall = OverlayMapping.toCreatorLayers(layouts.portrait, logoPath, web, idPrefix = "p:")
                sceneCompositor.setActiveCreatorOverlays(
                    layers = wide + OverlayMapping.effectLayers(effects, portrait = false, firstZ = wide.size),
                    portraitLayers = tall + OverlayMapping.effectLayers(effects, portrait = true, idPrefix = "p:", firstZ = tall.size),
                )
            }
        }
    }

    private val captureMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val runningFlag = AtomicBoolean(false)
    private val _isRunningFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
    override val isRunningFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = _isRunningFlow
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val displayManager by lazy {
        context.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager
    }
    @Volatile private var displayListenerRegistered = false

    private val displayListener = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != android.view.Display.DEFAULT_DISPLAY) return
            if (!runningFlag.get() || selectedVideoSource != VideoSourceKind.SCREEN_CAPTURE) return
            // Always follow the real display rotation when the phone flips between portrait menu and landscape game.
            // Blocking this after the first portrait onCapturedContentResize kept VirtualDisplay stuck in portrait,
            // making Android rotate the landscape game sideways and zoom it ~3x inside the 9:16 Short box.
            val (rw, rh) = currentDisplaySize() ?: return
            resizeScreenCaptureTo(rw, rh)
        }
    }

    private fun registerDisplayListener() {
        if (displayListenerRegistered) return
        displayListenerRegistered = true
        runCatching { displayManager.registerDisplayListener(displayListener, mainHandler) }
    }

    private fun unregisterDisplayListener() {
        if (!displayListenerRegistered) return
        displayListenerRegistered = false
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
    }

    private fun setRunning(running: Boolean) {
        runningFlag.set(running)
        _isRunningFlow.value = running
    }

    @Volatile private var selectedVideoSource: VideoSourceKind = VideoSourceKind.CAMERA_BACK
    @Volatile private var selectedAudio: AudioCaptureSelection = AudioCaptureSelection()
    @Volatile private var lifecycleOwnerProvider: () -> LifecycleOwner? = { null }
    @Volatile private var mediaProjectionProvider: () -> MediaProjection? = { null }

    @Volatile private var masterWidth: Int = DEFAULT_MASTER_WIDTH
    @Volatile private var masterHeight: Int = DEFAULT_MASTER_HEIGHT

    @Volatile private var masterPortrait = false
    @Volatile private var actualCapturePortrait = false

    override fun setMasterPortrait(portrait: Boolean) {
        masterPortrait = portrait
    }

    override fun applyOrientationLive(portrait: Boolean) {
        if (masterPortrait == portrait) return
        masterPortrait = portrait
        if (!runningFlag.get() || selectedVideoSource != VideoSourceKind.SCREEN_CAPTURE) return
        val longSide = maxOf(masterWidth, masterHeight)
        val shortSide = minOf(masterWidth, masterHeight)
        masterWidth = if (portrait) shortSide else longSide
        masterHeight = if (portrait) longSide else shortSide
        // Buffer size first, then the display, so the next frames already arrive with the new shape.
        val dpi = scaledDensityDpiFor(masterWidth, masterHeight)
        sceneCompositor.resizeMasterInput(masterWidth, masterHeight)
        (videoCaptureSource as? com.tgk.studio.core.media.capture.MediaProjectionCaptureSource)
            ?.resizeCapture(masterWidth, masterHeight, dpi)
    }

    /**
     * Resizes the active screen capture VirtualDisplay & GL input buffer to match the real orientation/aspect of the
     * phone screen (or captured app window on Android 14+). Prevents Android from rotating/shrinking a landscape game
     * inside a portrait VirtualDisplay when TGK starts in portrait and opens the game later.
     */
    private fun resizeScreenCaptureTo(rawW: Int, rawH: Int) {
        if (!runningFlag.get() || selectedVideoSource != VideoSourceKind.SCREEN_CAPTURE) return
        if (rawW < 100 || rawH < 100) return
        val (newW, newH) = computeMasterSizeForContent(rawW, rawH)
        val orientChanged = (newH > newW) != (masterHeight > masterWidth)
        val oldAspect = masterWidth.toFloat() / masterHeight.toFloat().coerceAtLeast(1f)
        val newAspect = newW.toFloat() / newH.toFloat().coerceAtLeast(1f)
        val aspectChanged = kotlin.math.abs(newAspect / oldAspect - 1f) > 0.03f
        if (!orientChanged && !aspectChanged) return
        masterWidth = newW
        masterHeight = newH
        actualCapturePortrait = newH > newW
        sceneCompositor.resizeMasterInput(newW, newH)
        (videoCaptureSource as? com.tgk.studio.core.media.capture.MediaProjectionCaptureSource)
            ?.resizeCapture(newW, newH, scaledDensityDpiFor(newW, newH))
    }

    /** Scales densityDpi proportionally to the VirtualDisplay size so Android mirrors the whole screen un-zoomed. */
    private fun scaledDensityDpiFor(targetW: Int, targetH: Int): Int {
        val baseDpi = context.resources.displayMetrics.densityDpi.coerceAtLeast(160)
        val real = currentDisplaySize() ?: return baseDpi
        val rawLong = maxOf(real.first, real.second).toFloat().coerceAtLeast(1f)
        val targetLong = maxOf(targetW, targetH).toFloat().coerceAtLeast(1f)
        return (baseDpi * (targetLong / rawLong)).toInt().coerceIn(160, baseDpi)
    }

    private fun computeMasterSizeForContent(rawW: Int, rawH: Int): Pair<Int, Int> {
        fun even(v: Float) = ((v.toInt() / 2) * 2).coerceAtLeast(256)
        val longCap = maxOf(masterWidth, masterHeight).coerceIn(640, DEFAULT_MASTER_WIDTH)
        val rawLong = maxOf(rawW, rawH).toFloat()
        val rawShort = minOf(rawW, rawH).toFloat()
        val aspect = (rawLong / rawShort.coerceAtLeast(1f)).coerceIn(1.2f, 2.6f)
        val shortSide = even(longCap / aspect)
        val longSide = even(longCap.toFloat())
        return if (rawH > rawW) shortSide to longSide else longSide to shortSide
    }

    override fun setMasterSizeHint(width: Int, height: Int) {
        // [width] x [height] is the landscape size; a portrait game swaps them (e.g. 1280x720 -> 720x1280).
        val w = width.coerceIn(640, DEFAULT_MASTER_WIDTH)
        val h = height.coerceIn(360, DEFAULT_MASTER_HEIGHT)
        if (isRunning) {
            // Allow live downscale (e.g. Preview started at 1080p, RAM Guard drops to 720p/540p before Go Live)
            // without stopping/revoking MediaProjection consent.
            if (selectedVideoSource != VideoSourceKind.SCREEN_CAPTURE) return
            val curLong = maxOf(masterWidth, masterHeight)
            val newLong = maxOf(w, h)
            if (newLong >= curLong) return
            val real = currentDisplaySize()
            val curAspect = if (real != null && real.first > 0 && real.second > 0) {
                maxOf(real.first, real.second).toFloat() / minOf(real.first, real.second).toFloat()
            } else {
                maxOf(masterWidth, masterHeight).toFloat() / minOf(masterWidth, masterHeight).toFloat().coerceAtLeast(1f)
            }
            val safeAspect = curAspect.coerceIn(1.2f, 2.6f)
            val shortSide = ((newLong / safeAspect).toInt() / 2 * 2).coerceAtLeast(256)
            val longSide = ((newLong / 2) * 2).coerceAtLeast(256)
            val portraitNow = masterHeight > masterWidth
            val targetW = if (portraitNow) shortSide else longSide
            val targetH = if (portraitNow) longSide else shortSide
            masterWidth = targetW
            masterHeight = targetH
            sceneCompositor.resizeMasterInput(targetW, targetH)
            (videoCaptureSource as? com.tgk.studio.core.media.capture.MediaProjectionCaptureSource)
                ?.resizeCapture(targetW, targetH, scaledDensityDpiFor(targetW, targetH))
            return
        }
        masterWidth = if (masterPortrait) h else w
        masterHeight = if (masterPortrait) w else h
    }

    private var videoCaptureSource: VideoCaptureSource? = null
    private var masterSurface: android.view.Surface? = null
    private var micCapture: AudioRecordCaptureEngine? = null
    private var internalAudioCapture: InternalAudioPlaybackCaptureEngine? = null
    // ~250 ms of 48 kHz stereo; mic thread pulls from it so game audio never drops chunks
    private val internalPcmFifo = PcmFifo(48_000 * 2 / 4)

    /** Screen capture is used for gameplay, so capture the game's own audio as well (Android 10+). */
    private fun effectiveAudio(): AudioCaptureSelection {
        val base = selectedAudio
        val wantsInternal = base.enableInternalAudio ||
            (selectedVideoSource == VideoSourceKind.SCREEN_CAPTURE && android.os.Build.VERSION.SDK_INT >= 29)
        return base.copy(enableInternalAudio = wantsInternal)
    }

    private fun createSource(kind: VideoSourceKind): VideoCaptureSource = when (kind) {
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
                unregisterDisplayListener()
                setRunning(false)
            },
            onCapturedSizeChanged = { w, h ->
                resizeScreenCaptureTo(w, h)
            },
        )
    }

    override suspend fun switchVideoSource(source: VideoSourceKind): TgkResult<Unit> = captureMutex.withLock {
        val previous = selectedVideoSource
        selectedVideoSource = source
        sceneCompositor.setCameraBase(source != VideoSourceKind.SCREEN_CAPTURE)
        val surface = masterSurface
        if (!runningFlag.get() || surface == null) return@withLock TgkResult.Success(Unit)
        if (previous == source) return@withLock TgkResult.Success(Unit)

        val preflight = permissionManager.evaluatePreflight(
            StreamSessionConfig(
                videoSource = source,
                videoEncode = VideoEncodeRequest(),
                audioCapture = effectiveAudio(),
                target = BroadcastTargetSpec("master-switch", "rtmps://preflight.local/live", "preflight", ""),
            ),
        )
        if (!preflight.isSatisfied) {
            selectedVideoSource = previous
            sceneCompositor.setCameraBase(previous != VideoSourceKind.SCREEN_CAPTURE)
            if (preflight.missingRuntimePermissions.isNotEmpty()) {
                permissionManager.requestRuntimePermissions(preflight.missingRuntimePermissions)
            } else if (preflight.needsMediaProjectionConsent) {
                permissionManager.requestScreenCapture()
            }
            return@withLock TgkResult.Failure(
                TgkError.Authentication(
                    code = "PERMISSIONS_REQUIRED",
                    userMessage = TgkI18n.t("Allow the permission, then select the source again.", "Permission allow karke source dobara select karo."),
                ),
            )
        }

        // One persistent compositor surface: swap only the capture behind it; encoders/RTMP keep running.
        val densityDpi = if (selectedVideoSource == VideoSourceKind.SCREEN_CAPTURE) {
            scaledDensityDpiFor(masterWidth, masterHeight)
        } else {
            context.resources.displayMetrics.densityDpi
        }
        runCatching { videoCaptureSource?.stopCapture() }
        videoCaptureSource = null
        val replacement = createSource(source)
        val started = replacement.startCapture(surface, masterWidth, masterHeight, densityDpi)
        if (started is TgkResult.Failure) {
            replacement.stopCapture()
            selectedVideoSource = previous
            sceneCompositor.setCameraBase(previous != VideoSourceKind.SCREEN_CAPTURE)
            val restore = createSource(previous)
            if (restore.startCapture(surface, masterWidth, masterHeight, densityDpi) is TgkResult.Success) {
                videoCaptureSource = restore
            }
            return@withLock started
        }
        videoCaptureSource = replacement
        if (source == VideoSourceKind.SCREEN_CAPTURE) registerDisplayListener() else unregisterDisplayListener()
        TgkResult.Success(Unit)
    }

    override val isRunning: Boolean
        get() = runningFlag.get()

    fun attachHostProviders(
        lifecycleOwner: () -> LifecycleOwner?,
        mediaProjection: () -> MediaProjection?,
    ) {
        lifecycleOwnerProvider = lifecycleOwner
        mediaProjectionProvider = mediaProjection
    }

    fun configureMasterSources(
        videoSource: VideoSourceKind,
        audioSelection: AudioCaptureSelection,
    ) {
        selectedVideoSource = videoSource
        selectedAudio = audioSelection
    }

    /**
     * Starts the master capture. If the phone first has to show a permission dialog (mic / screen capture),
     * we wait for the answer and carry on by ourselves, so the person does not have to tap Go Live a second time.
     */
    override suspend fun ensureStarted(): TgkResult<Unit> {
        var result = ensureStartedOnce()
        var attempts = 0
        while (
            attempts < 3 &&
            result is TgkResult.Failure &&
            (result.error as? TgkError.Authentication)?.code == "PERMISSIONS_REQUIRED"
        ) {
            attempts++
            // A system dialog is open now. Poll (max ~60 s) until the permissions and the projection are really there.
            var waitedMs = 0L
            var ready = false
            while (waitedMs < 60_000L) {
                kotlinx.coroutines.delay(400)
                waitedMs += 400
                if (capturePermissionsReady()) { ready = true; break }
            }
            if (!ready) return result
            result = ensureStartedOnce()
        }
        return result
    }

    private fun capturePermissionsReady(): Boolean {
        val preflight = permissionManager.evaluatePreflight(
            StreamSessionConfig(
                videoSource = selectedVideoSource,
                videoEncode = VideoEncodeRequest(),
                audioCapture = effectiveAudio(),
                target = BroadcastTargetSpec("master-capture-preflight", "rtmps://preflight.local/live", "preflight", ""),
            ),
        )
        if (!preflight.isSatisfied) return false
        return selectedVideoSource != VideoSourceKind.SCREEN_CAPTURE || mediaProjectionProvider() != null
    }

    /** The phone's real screen shape (long / short side); cached so the editor and the capture agree. */
    override val captureAspect: Float
        get() = realDisplayAspect()

    private fun currentDisplaySize(): Pair<Int, Int>? {
        val display = displayManager.getDisplay(android.view.Display.DEFAULT_DISPLAY) ?: return null
        val dm = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(dm)
        if (dm.widthPixels <= 0 || dm.heightPixels <= 0) return null
        val long = maxOf(dm.widthPixels, dm.heightPixels)
        val short = minOf(dm.widthPixels, dm.heightPixels)
        // Use display.rotation as the authoritative orientation (some ROMs report stale width/height mid-rotation).
        val landscapeByRotation = display.rotation == android.view.Surface.ROTATION_90 ||
            display.rotation == android.view.Surface.ROTATION_270
        return if (landscapeByRotation) long to short else short to long
    }

    private fun realDisplayAspect(): Float {
        val (w, h) = currentDisplaySize() ?: return 16f / 9f
        val long = maxOf(w, h).toFloat()
        val short = minOf(w, h).toFloat()
        return if (short > 0f && long / short in 1.2f..2.6f) long / short else 16f / 9f
    }

    /**
     * Shapes the captured picture to match the phone's real display orientation and aspect right now.
     * Starting a landscape VirtualDisplay while TGK is in portrait makes Android rotate and shrink the screen;
     * the display listener / onCapturedContentResize then flips it smoothly once a landscape game opens.
     */
    private fun matchMasterToDisplay() {
        if (selectedVideoSource != VideoSourceKind.SCREEN_CAPTURE) return
        val real = currentDisplaySize()
        if (real != null) {
            val (newW, newH) = computeMasterSizeForContent(real.first, real.second)
            masterWidth = newW
            masterHeight = newH
            actualCapturePortrait = newH > newW
        } else {
            val aspect = realDisplayAspect()
            fun even(v: Float) = (v.toInt() / 2) * 2
            if (masterPortrait) {
                masterWidth = even(masterHeight / aspect)
            } else {
                masterHeight = even(masterWidth / aspect)
            }
        }
    }

    private suspend fun ensureStartedOnce(): TgkResult<Unit> = captureMutex.withLock {
        if (runningFlag.get()) return@withLock TgkResult.Success(Unit)
        matchMasterToDisplay()

        val preflightConfig = StreamSessionConfig(
            videoSource = selectedVideoSource,
            videoEncode = VideoEncodeRequest(),
            audioCapture = effectiveAudio(),
            target = BroadcastTargetSpec(
                destinationId = "master-capture-preflight",
                ingestUrl = "rtmps://preflight.local/live",
                keystoreSecretAlias = "preflight",
                encryptedStreamKey = "",
            ),
        )
        val preflight = permissionManager.evaluatePreflight(preflightConfig)
        if (!preflight.isSatisfied) {
            // Show the OS dialogs (runtime permissions first, screen-capture consent afterwards).
            if (preflight.missingRuntimePermissions.isNotEmpty()) {
                permissionManager.requestRuntimePermissions(preflight.missingRuntimePermissions)
            } else if (preflight.needsMediaProjectionConsent) {
                permissionManager.requestScreenCapture()
            }
            return@withLock TgkResult.Failure(
                TgkError.Authentication(
                    code = "PERMISSIONS_REQUIRED",
                    userMessage = TgkI18n.t("Allow the permissions (camera/mic/screen), then tap Go Live again.", "Permission allow karo (camera/mic/screen), phir Go Live dobara dabao."),
                ),
            )
        }

        if (selectedVideoSource == VideoSourceKind.SCREEN_CAPTURE && mediaProjectionProvider() == null) {
            // Consent was given earlier but the projection is gone (service restarted / revoked): ask again.
            permissionManager.markProjectionActive(false)
            permissionManager.requestScreenCapture()
            return@withLock TgkResult.Failure(
                TgkError.Authentication(
                    code = "PERMISSIONS_REQUIRED",
                    userMessage = TgkI18n.t("Allow screen capture again, then tap Go Live.", "Screen capture permission dobara allow karo, phir Go Live dabao."),
                ),
            )
        }

        val masterInputSurface = when (
            val glStart = sceneCompositor.startMasterScene(
                sourceWidth = masterWidth,
                sourceHeight = masterHeight,
            )
        ) {
            is TgkResult.Failure -> return@withLock glStart
            is TgkResult.Success -> glStart.data
        }

        sceneCompositor.setCameraBase(selectedVideoSource != VideoSourceKind.SCREEN_CAPTURE)
        val source = createSource(selectedVideoSource)

        val densityDpi = if (selectedVideoSource == VideoSourceKind.SCREEN_CAPTURE) {
            scaledDensityDpiFor(masterWidth, masterHeight)
        } else {
            context.resources.displayMetrics.densityDpi
        }
        val videoStart = source.startCapture(
            targetSurface = masterInputSurface,
            width = masterWidth,
            height = masterHeight,
            densityDpi = densityDpi,
        )
        if (videoStart is TgkResult.Failure) {
            source.stopCapture()
            sceneCompositor.release()
            if ((videoStart.error as? TgkError.Authentication)?.code == "MEDIA_PROJECTION_SECURITY_ERROR") {
                // Android lets one screen-capture consent be used for ONE capture session. A retry after a failed
                // start needs a fresh consent, otherwise every further Go Live fails the same way.
                permissionManager.markProjectionActive(false)
                permissionManager.requestScreenCapture()
            }
            return@withLock videoStart
        }
        videoCaptureSource = source
        masterSurface = masterInputSurface
        startOverlaySync()
        if (facecamWanted) {
            // Facecam failure must not block the stream itself.
            runCatching { startFacecamLocked() }
        }

        val audioRes = startMasterAudioLocked()
        if (audioRes is TgkResult.Failure) {
            stopInternalLocked()
            return@withLock audioRes
        }

        setRunning(true)
        if (selectedVideoSource == VideoSourceKind.SCREEN_CAPTURE) {
            registerDisplayListener()
            // Catch a rotation that happened during the permission dialog before the listener was active.
            currentDisplaySize()?.let { (rw, rh) -> resizeScreenCaptureTo(rw, rh) }
        }
        TgkResult.Success(Unit)
    }

    override suspend fun stopIfUnused() = captureMutex.withLock {
        if (!runningFlag.get()) return@withLock
        stopInternalLocked()
    }

    private fun startMasterAudioLocked(): TgkResult<Unit> {
        val audioCfg = effectiveAudio()
        internalSilence.reset()
        gameAudioNotice = null
        checkBluetoothMic(audioCfg.preferredMicDeviceId.takeIf { audioCfg.enableMicrophone })
        if (audioCfg.enableInternalAudio) {
            val internal = InternalAudioPlaybackCaptureEngine(context, dispatchers.io)
            val res = internal.start(
                scope = scope,
                mediaProjection = mediaProjectionProvider(),
                sampleRateHz = audioCfg.sampleRateHz,
                channelCount = audioCfg.channelCount,
                onChunk = { chunk ->
                    internalPcmFifo.write(chunk.samples)
                    val silent = internalSilence.observeFrame(chunk.rmsDbfs, System.currentTimeMillis()) ==
                        com.tgk.studio.domain.audio.InternalAudioCaptureStatus.SILENT_OR_RESTRICTED_BY_APP
                    val wanted = if (silent) {
                        TgkI18n.t("Game sound is not coming through. Some games block audio capture (an Android rule). Keep the mic on or check the in-game sound.", "Game ki awaaz nahi aa rahi. Kuch games apni awaaz capture karne nahi dete (Android ka niyam). Mic chalu rakho ya game me sound check karo.")
                    } else null
                    if (wanted != gameAudioNotice) {
                        gameAudioNotice = wanted
                        publishAudioNotice()
                    }
                    if (!audioCfg.enableMicrophone) {
                        val gameOnly = AudioPcmMixer.mix(listOf(MixerInputChannel(chunk.samples, gameGainDb, gameMuted)))
                        val bytes = AudioPcmMixer.shortsToLittleEndianBytes(gameOnly)
                        encoderPipelineFactory.submitMasterAudioPcm(bytes, chunk.presentationTimeUs)
                    }
                },
                onError = {},
            )
            if (res is TgkResult.Failure) {
                internal.stopAndRelease()
                return res
            }
            internalAudioCapture = internal
        }

        if (audioCfg.enableMicrophone) {
            val mic = AudioRecordCaptureEngine(context, dispatchers.io)
            val voice = com.tgk.studio.core.audio.VoiceProcessor(audioCfg.sampleRateHz, audioCfg.channelCount)
            val res = mic.start(
                scope = scope,
                sampleRateHz = audioCfg.sampleRateHz,
                channelCount = audioCfg.channelCount,
                preferredDeviceId = audioCfg.preferredMicDeviceId,
                onChunk = { chunk ->
                    val internalSamples = internalPcmFifo.read(chunk.samples.size)
                    val micSamples = if (micMuted) ShortArray(chunk.samples.size) else voice.process(chunk.samples, voicePreset)
                    val micGain = micGainDb
                    if (!micMuted && kotlin.math.abs(chunk.rmsDbfs - _micLevelDbfs.value) >= 1.5f) {
                        _micLevelDbfs.value = chunk.rmsDbfs
                    }
                    // Smart Audio Ducking: smoothly lower game sound by ~8 dB while speaking into the mic.
                    val effectiveGameGainDb = if (duckingEnabled && !micMuted) {
                        val nowMs = System.currentTimeMillis()
                        if (chunk.rmsDbfs > -32f) duckingLastVoiceMs = nowMs
                        val targetDuck = if (nowMs - duckingLastVoiceMs < 650L) -8f else 0f
                        duckGainDb += (targetDuck - duckGainDb) * if (targetDuck < duckGainDb) 0.35f else 0.08f
                        gameGainDb + duckGainDb
                    } else {
                        duckGainDb = 0f
                        gameGainDb
                    }
                    val mixed = if (internalSamples != null) {
                        AudioPcmMixer.mix(
                            listOf(
                                MixerInputChannel(micSamples, micGain),
                                MixerInputChannel(internalSamples, effectiveGameGainDb, gameMuted),
                            ),
                        )
                    } else {
                        AudioPcmMixer.mix(listOf(MixerInputChannel(micSamples, micGain)))
                    }
                    val bytes = AudioPcmMixer.shortsToLittleEndianBytes(mixed)
                    encoderPipelineFactory.submitMasterAudioPcm(bytes, chunk.presentationTimeUs)
                },
                onError = {},
            )
            if (res is TgkResult.Failure) {
                mic.stopAndRelease()
                return res
            }
            micCapture = mic
        }
        return TgkResult.Success(Unit)
    }

    private suspend fun stopInternalLocked() {
        unregisterDisplayListener()
        setRunning(false)
        runCatching { stopFacecamLocked() }
        overlayJob?.cancel()
        overlayJob = null
        webOverlayRenderer.stop()
        _micLevelDbfs.value = -96f
        gameAudioNotice = null
        bluetoothNotice = null
        publishAudioNotice()
        runCatching { videoCaptureSource?.stopCapture() }
        videoCaptureSource = null
        masterSurface = null

        runCatching { micCapture?.stopAndRelease() }
        micCapture = null

        runCatching { internalAudioCapture?.stopAndRelease() }
        internalAudioCapture = null
        internalPcmFifo.clear()

        runCatching { sceneCompositor.release() }
    }

    private companion object {
        const val DEFAULT_MASTER_WIDTH = 1920
        const val DEFAULT_MASTER_HEIGHT = 1080
    }
}
