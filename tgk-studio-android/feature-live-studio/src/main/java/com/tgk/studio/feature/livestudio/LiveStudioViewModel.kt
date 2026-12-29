package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.i18n.TgkI18n
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgk.studio.core.recording.RecordingPaths
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.MasterCaptureController
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputEncodingProfile
import com.tgk.studio.domain.multioutput.ScenePreviewController
import com.tgk.studio.domain.multioutput.StreamSecretProtector
import java.util.UUID
import com.tgk.studio.domain.audio.AudioMixerEngine
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.MultiOutputEngineSnapshot
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import com.tgk.studio.domain.model.OrientationProfile
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.streaming.MediaEngine
import com.tgk.studio.domain.streaming.StreamLifecycleState
import com.tgk.studio.domain.streaming.StreamRuntimeTelemetry
import com.tgk.studio.domain.streaming.VideoSourceKind
import com.tgk.studio.domain.studio.BroadcastPreparationDraft
import com.tgk.studio.domain.studio.BroadcastPreparationService
import com.tgk.studio.domain.studio.StudioOverlayService
import com.tgk.studio.domain.studio.OverlayLayerModel
import com.tgk.studio.domain.studio.StudioSceneService
import com.tgk.studio.domain.studio.SceneWorkspaceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class HealthSeverity { OK, INFO, WARNING, CRITICAL }

data class StreamHealthLine(
    val name: String,
    val message: String,
    val severity: HealthSeverity,
    val detail: String = "",
)

enum class PreviewLayoutMode {
    DUAL_LANDSCAPE_AND_PORTRAIT,
    LANDSCAPE_ONLY,
    PORTRAIT_ONLY,
}

data class LiveStudioControlsState(
    val selectedVideoSource: VideoSourceKind = VideoSourceKind.CAMERA_BACK,
    val cameraEnabled: Boolean = true,
    val torchOn: Boolean = false,
    val showChatPanel: Boolean = true,
    val orientation: OutputOrientation = OutputOrientation.LANDSCAPE_16_9,
    val previewLayoutMode: PreviewLayoutMode = PreviewLayoutMode.DUAL_LANDSCAPE_AND_PORTRAIT,
    val resolution: OutputResolution = OutputResolution.HD_720P_LANDSCAPE,
    val fps: Int = 30,
    val bitrateKbps: Int = 4500,
    val isMasterCaptureRunning: Boolean = false,
    val statusNotice: String? = null,
    /** Game (installed app) the user wants to stream when capturing the screen. */
    val selectedGame: GameInfo? = null,
    val showGameDialog: Boolean = false,
    /** User chose TgkI18n.t("entire screen, no game", "poori screen, bina game") so we stop asking this session. */
    val skipGamePick: Boolean = false,
    val gameDialogPending: GamePendingAction? = null,
    val selectedOverlayId: String? = null,
    /** Centre snap guides shown while dragging an overlay in the scene editor. */
    val snapGuideVertical: Boolean = false,
    val snapGuideHorizontal: Boolean = false,
    val facecamOn: Boolean = false,
    val facecamFront: Boolean = true,
    val facecamRotation: Int = 0,
    val facecamMirror: Boolean = true,
    /** Lowers the bitrate by itself when the phone gets hot. */
    val autoQuality: Boolean = true,
    val autoQualityPercent: Int = 100,
    /** Viewer chat is drawn on the stream video. */
    val chatOnVideo: Boolean = false,
    /** The game on the screen is a portrait game (phone held upright). */
    val gamePortrait: Boolean = false,
    /** Marker times (ms since this live started). */
    val markersMs: List<Long> = emptyList(),
)

data class GameInfo(val packageName: String, val label: String, val isGame: Boolean)

data class GoLiveForm(
    val selectedKeys: Set<String> = emptySet(),
    val title: String = "",
    val privacy: com.tgk.studio.domain.platform.BroadcastPrivacy = com.tgk.studio.domain.platform.BroadcastPrivacy.PUBLIC,
    val alsoVertical: Boolean = false,
    /** Only the 9:16 output goes live (no 16:9). Chosen on the Stream Setup screen. */
    val portraitOnly: Boolean = false,
    /** Channels that go live in 9:16 while the others stay 16:9 (only used when 2+ channels are chosen). */
    val portraitKeys: Set<String> = emptySet(),
    val madeForKids: Boolean = false,
    val lowLatency: Boolean = true,
    // DVR OFF by default: YouTube gives "ultraLow" (~2-5 s) latency only without DVR; with DVR it is just "low".
    val dvr: Boolean = false,
    val description: String = "",
    /** Local copy of the picked thumbnail (null = YouTube picks a frame). */
    val thumbnailPath: String? = null,
)

fun LiveAccountOption.formKey(): String = "${platform.name}:$accountId"

/** One-tap quality choices. Bitrates follow common platform recommendations (YouTube/Facebook live). */
enum class QualityPreset(val label: String, val shortHeight: Int, val fps: Int, val bitrateKbps: Int, private val hintEn: String, private val hintHi: String = hintEn) {
    LIGHT_540P30("Light 540p30", 540, 30, 2000, "Low data / older phone", "Kam net/purana phone"),
    MID_720P30("Mid-range 720p30", 720, 30, 3500, "Safe for mid-range phones", "Mid-range phone ke liye safe"),
    GAMING_720P60("Gaming 720p60", 720, 60, 6000, "Smooth gameplay"),
    SAFE_1080P30("1080p Safe", 1080, 30, 4500, "Sharp and stable (best for 2+ channels)", "Sharp aur stable (2+ channel ke liye best)"),
    HD_1080P30("HD 1080p30", 1080, 30, 6000, "Sharp, low motion", "Sharp, kam motion"),
    PRO_1080P60("Pro 1080p60", 1080, 60, 9000, "Flagship phone + fast net"),
    ;

    val hint: String get() = TgkI18n.t(hintEn, hintHi)
}

enum class GamePendingAction { START_STREAM, START_ACCOUNT_LIVE }

data class LiveStudioUiState(
    val controls: LiveStudioControlsState = LiveStudioControlsState(),
    val mediaState: StreamLifecycleState = StreamLifecycleState.Idle,
    val mediaTelemetry: StreamRuntimeTelemetry = StreamRuntimeTelemetry(),
    val multiOutput: MultiOutputEngineSnapshot = MultiOutputEngineSnapshot(),
    val audio: AudioStudioState = AudioStudioState(),
    val sceneState: SceneWorkspaceState = SceneWorkspaceState(),
    val overlayLayers: List<OverlayLayerModel> = emptyList(),
    val prepDraft: BroadcastPreparationDraft = BroadcastPreparationDraft(),
    val micLevelDbfs: Float = -96f,
) {
    val localRecordingIds: Set<String>
        get() = multiOutput.destinations.filter { it.adapterKey == RecordingPaths.ADAPTER_KEY }.map { it.id }.toSet()

    /** Live network outputs only. */
    val liveStreamOutputCount: Int
        get() = multiOutput.statuses.filter { (id, st) -> id !in localRecordingIds && st is OutputConnectionStatus.Live }.size

    val isMasterRunning: Boolean
        get() = multiOutput.isMasterCaptureActive || controls.isMasterCaptureRunning

    val streamHealth: List<StreamHealthLine>
        get() = multiOutput.destinations
            .filter { it.id !in localRecordingIds && multiOutput.statuses[it.id] is OutputConnectionStatus.Live }
            .map { d ->
                val t = multiOutput.telemetry[d.id] ?: return@map StreamHealthLine(d.displayName, TgkI18n.t("Starting to send data…", "Data bhejna shuru ho raha hai…"), HealthSeverity.INFO)
                val sinceMs = System.currentTimeMillis() - t.lastPacketAtEpochMs
                val (msg, sev) = when {
                    t.videoPacketsSent == 0L && t.audioPacketsSent > 0L ->
                        TgkI18n.t("No video frames are going out (audio only). Check the camera/screen source.", "Video frames nahi ja rahe (sirf audio). Camera/screen source check karo.") to HealthSeverity.CRITICAL
                    t.lastPacketAtEpochMs > 0L && sinceMs > 5_000L ->
                        TgkI18n.t("Data stalled (nothing sent for ${sinceMs / 1000}s).", "Data ruk gaya (${sinceMs / 1000}s se kuch nahi gaya).") to HealthSeverity.CRITICAL
                    t.videoPacketsSent > 0L && t.currentBandwidthBps < 300_000L ->
                        TgkI18n.t("Video is going out but the bitrate is low (the scene may be static).", "Video ja raha hai par bitrate kam hai (scene static ho sakta hai).") to HealthSeverity.WARNING
                    t.videoPacketsSent > 0L -> TgkI18n.t("Stream is running: the platform is receiving data.", "Stream chal rahi hai: platform ko data mil raha hai.") to HealthSeverity.OK
                    else -> TgkI18n.t("Starting to send data…", "Data bhejna shuru ho raha hai…") to HealthSeverity.INFO
                }
                StreamHealthLine(
                    name = d.displayName,
                    message = msg,
                    severity = sev,
                    detail = "Video ${t.videoPacketsSent} · Audio ${t.audioPacketsSent} · ${"%.1f".format(t.totalBytesSent / 1_048_576.0)} MB · ${t.currentBandwidthBps / 1000} kbps",
                )
            }

    val isStreamingLive: Boolean
        get() = mediaState is StreamLifecycleState.Live || liveStreamOutputCount > 0

    val totalDroppedFrames: Long
        get() = mediaTelemetry.droppedVideoFrames +
            multiOutput.telemetry.values.sumOf { it.droppedFrames }

    val networkHealthLabel: String
        get() = when {
            multiOutput.statuses.values.any { it is OutputConnectionStatus.Failed } -> "DEGRADED"
            multiOutput.statuses.values.any { it is OutputConnectionStatus.Reconnecting } -> "RECONNECTING"
            isStreamingLive -> "CONNECTED"
            else -> "STANDBY"
        }
}

@HiltViewModel
class LiveStudioViewModel @Inject constructor(
    private val mediaEngine: MediaEngine,
    private val multiOutputEngine: MultiOutputEngine,
    private val audioMixerEngine: AudioMixerEngine,
    private val sceneService: StudioSceneService,
    private val overlayService: StudioOverlayService,
    private val broadcastPrepService: BroadcastPreparationService,
    private val masterCapture: MasterCaptureController,
    private val accountLive: AccountLiveController,
    private val encoderPreflight: com.tgk.studio.domain.multioutput.ConcurrentEncoderPreflightProbe,
    private val interactionManager: com.tgk.studio.domain.interaction.VtuberAndInteractionManager,
    val previewController: ScenePreviewController,
    private val secretProtector: StreamSecretProtector,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val markerRecorder: MarkerRecorder,
    private val twitchChat: TwitchChatReader,
) : ViewModel() {

    /** Warning about game sound being blocked or a low-quality Bluetooth mic (null = fine). */
    val audioNotice: kotlinx.coroutines.flow.StateFlow<String?> get() = masterCapture.audioNotice

    /** Latest real viewer chat messages (from the official platform chat APIs). */
    val chatMessages: kotlinx.coroutines.flow.StateFlow<List<com.tgk.studio.domain.interaction.UnifiedChatMessage>> =
        interactionManager.state
            .map { st -> st.chatMessages.filter { !it.isRemovedByModeration }.takeLast(30) }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val gamePrefs = appContext.getSharedPreferences("tgk_live_prefs", android.content.Context.MODE_PRIVATE)
    /** Focus mode: free RAM from other apps when a game preview/live starts (switch in Screen settings). */
    private val _focusMode = MutableStateFlow(FocusBooster.isEnabled(appContext))
    val focusMode: kotlinx.coroutines.flow.StateFlow<Boolean> = _focusMode
    private val _focusNote = MutableStateFlow(focusNoteText(FocusBooster.lastNote(appContext)))
    val focusNote: kotlinx.coroutines.flow.StateFlow<String?> = _focusNote

    fun setFocusMode(on: Boolean) {
        FocusBooster.setEnabled(appContext, on)
        _focusMode.value = on
    }

    private fun focusNoteText(raw: String?): String? {
        val parts = raw?.split("|") ?: return null
        val apps = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val mb = parts.getOrNull(1)?.toLongOrNull() ?: return null
        val strong = parts.getOrNull(2) == "1"
        return if (strong) TgkI18n.t(
            "Last time: $apps apps force-stopped, about $mb MB freed.",
            "Pichhli baar: $apps apps force-stop kiye, lagbhag $mb MB RAM free hui.",
        ) else TgkI18n.t(
            "Last time: $apps apps cleared, about $mb MB freed.",
            "Pichhli baar: $apps apps band kiye, lagbhag $mb MB RAM free hui.",
        )
    }

    private val _shizuku = MutableStateFlow(ShizukuCleaner.state())

    /** Strong clean (Shizuku helper app): NOT_RUNNING, NEED_PERMISSION or READY. Re-read every few seconds by the Go Live page. */
    val shizukuState: kotlinx.coroutines.flow.StateFlow<ShizukuCleaner.State> = _shizuku

    fun refreshShizuku() {
        _shizuku.value = ShizukuCleaner.state()
    }

    fun requestShizukuPermission() {
        ShizukuCleaner.requestPermission()
    }

    /** Opens the Shizuku helper app (installed) or its download page (not installed). */
    fun openShizukuApp() {
        val pm = appContext.packageManager
        val launch = pm.getLaunchIntentForPackage(ShizukuCleaner.SHIZUKU_PACKAGE)
        val intent = launch ?: android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://shizuku.rikka.app/download/"),
        )
        runCatching { appContext.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /**
     * Before the live starts: clear other apps one more time and look at the RAM that is really left. If it is still
     * low, THIS live goes out in a lighter size (the saved preset is not changed), because a 1080p portrait stream
     * needs a lot of RAM for its video buffers and Android closes the app first when the game takes the rest.
     */
    private suspend fun ramGuardBeforeLive(c: LiveStudioControlsState): RamGuardChoice {
        val keep = setOfNotNull(c.selectedGame?.packageName, gamePrefs.getString("last_game_pkg", null))
        if (_focusMode.value) {
            runCatching { FocusBooster.boost(appContext, keep) }
            _focusNote.value = focusNoteText(FocusBooster.lastNote(appContext))
        }
        refreshRam()
        val free = _ramInfo.value?.freeMb ?: return RamGuardChoice(c.resolution.width, c.resolution.height, c.fps, c.bitrateKbps, null)
        val shortSide = minOf(c.resolution.width, c.resolution.height)
        val longSide = maxOf(c.resolution.width, c.resolution.height)
        // The streamer chose the quality (1080p30 for RE6): never shrink the picture behind their back. Only 60 fps is
        // capped to 30 when RAM is very low (the picture size stays), and a warning tells them what to do.
        return when {
            free < 1500L && c.fps > 30 -> RamGuardChoice(
                longSide, shortSide, 30, c.bitrateKbps,
                TgkI18n.t(
                    "Phone RAM is very low ($free MB free): fps set to 30. Close other apps or turn on Strong clean.",
                    "Phone ki RAM bahut kam hai ($free MB free): fps 30 kiya. Baaki apps band karo ya Strong clean on karo.",
                ),
            )
            free < 1500L -> RamGuardChoice(
                longSide, shortSide, c.fps, c.bitrateKbps,
                TgkI18n.t(
                    "Phone RAM is low ($free MB free): quality kept. Close other apps or turn on Strong clean.",
                    "Phone ki RAM kam hai ($free MB free): quality wahi rakhi. Baaki apps band karo ya Strong clean on karo.",
                ),
            )
            else -> RamGuardChoice(longSide, shortSide, c.fps, c.bitrateKbps, null)
        }
    }

    private class RamGuardChoice(val width: Int, val height: Int, val fps: Int, val bitrateKbps: Int, val notice: String?)

    data class RamInfo(val freeMb: Long, val totalMb: Long)

    private val _ramInfo = MutableStateFlow<RamInfo?>(null)
    val ramInfo: kotlinx.coroutines.flow.StateFlow<RamInfo?> = _ramInfo

    /** Phone RAM right now (free / total), shown on the Go Live page so the streamer knows before starting. */
    fun refreshRam() {
        val am = appContext.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        _ramInfo.value = RamInfo(info.availMem / (1024L * 1024L), info.totalMem / (1024L * 1024L))
    }

    /** "RAM saaf karo" button: clears other apps from the background right now (works even when Focus mode is off). */
    fun cleanRamNow() {
        val keep = setOfNotNull(controls.value.selectedGame?.packageName, gamePrefs.getString("last_game_pkg", null))
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { FocusBooster.boost(appContext, keep) }
            _focusNote.value = focusNoteText(FocusBooster.lastNote(appContext))
            refreshRam()
        }
    }

    private fun runFocusBoost() {
        if (!_focusMode.value) return
        val keep = setOfNotNull(controls.value.selectedGame?.packageName, gamePrefs.getString("last_game_pkg", null))
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { FocusBooster.boost(appContext, keep) }
            _focusNote.value = focusNoteText(FocusBooster.lastNote(appContext))
        }
    }

    private val _installedApps = kotlinx.coroutines.flow.MutableStateFlow<List<GameInfo>>(emptyList())
    val installedApps: kotlinx.coroutines.flow.StateFlow<List<GameInfo>> = _installedApps

    private fun needsGamePick(): Boolean {
        val c = controls.value
        // Prism style: in single-app mode Android's own picker chooses the app, so TGK never asks for a game itself.
        if (!com.tgk.studio.core.ui.settings.TgkSettings.captureEntireScreen(appContext)) return false
        return c.selectedVideoSource == VideoSourceKind.SCREEN_CAPTURE && c.selectedGame == null && !c.skipGamePick
    }

    fun openGamePicker(pending: GamePendingAction? = null) {
        controls.update { it.copy(showGameDialog = true, gameDialogPending = pending) }
        if (_installedApps.value.isEmpty()) {
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
                _installedApps.value = loadLaunchableApps()
            }
        }
    }

    fun dismissGameDialog() {
        controls.update { it.copy(showGameDialog = false, gameDialogPending = null) }
    }

    fun pickGame(game: GameInfo) {
        gamePrefs.edit().putString("last_game_pkg", game.packageName).apply()
        val pending = controls.value.gameDialogPending
        controls.update { it.copy(selectedGame = game, showGameDialog = false, gameDialogPending = null) }
        upsertGameOverlay(game.label)
        resumePending(pending)
    }

    fun skipGamePick() {
        val pending = controls.value.gameDialogPending
        controls.update { it.copy(skipGamePick = true, showGameDialog = false, gameDialogPending = null) }
        resumePending(pending)
    }

    fun clearGame() {
        gamePrefs.edit().remove("last_game_pkg").apply()
        controls.update { it.copy(selectedGame = null, skipGamePick = false) }
        overlayService.removeLayer(GAME_OVERLAY_ID)
    }

    private fun resumePending(p: GamePendingAction?) {
        when (p) {
            GamePendingAction.START_STREAM -> toggleStreaming()
            GamePendingAction.START_ACCOUNT_LIVE -> goLiveWithAccounts()
            null -> Unit
        }
    }

    /** "Playing: <game>" text shown on the stream; the user can edit or hide it in the overlay panel. */
    private fun upsertGameOverlay(label: String) {
        val text = "Playing: $label".take(42)
        val exists = overlayService.layers.value.any { it.id == GAME_OVERLAY_ID }
        if (exists) {
            overlayService.updateLayer(GAME_OVERLAY_ID) { it.copy(title = text, textContent = text) }
        } else {
            overlayService.addLayer(
                OverlayLayerModel(
                    id = GAME_OVERLAY_ID,
                    title = text,
                    mediaType = com.tgk.studio.domain.studio.OverlayMediaType.TEXT,
                    textContent = text,
                    positionXPercent = 2f,
                    positionYPercent = 88f,
                ),
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun loadLaunchableApps(): List<GameInfo> {
        val pm = appContext.packageManager
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .asSequence()
            .map { it.activityInfo.applicationInfo }
            .filter { it.packageName != appContext.packageName }
            .distinctBy { it.packageName }
            .map { ai ->
                val isGame = ai.category == android.content.pm.ApplicationInfo.CATEGORY_GAME ||
                    (ai.flags and android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0
                GameInfo(ai.packageName, pm.getApplicationLabel(ai).toString(), isGame)
            }
            .sortedWith(compareByDescending<GameInfo> { it.isGame }.thenBy { it.label.lowercase() })
            .toList()
    }

    private fun launchSelectedGame() {
        runFocusBoost()
        val game = controls.value.selectedGame ?: return
        if (controls.value.selectedVideoSource != VideoSourceKind.SCREEN_CAPTURE) return
        // In single-app mode the streamer already picked the app in Android's dialog; opening another one would hide it.
        if (!com.tgk.studio.core.ui.settings.TgkSettings.captureEntireScreen(appContext)) return
        viewModelScope.launch {
            kotlinx.coroutines.delay(700)
            runCatching {
                appContext.packageManager.getLaunchIntentForPackage(game.packageName)
                    ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    ?.let { appContext.startActivity(it) }
            }
        }
    }

    private val controls = MutableStateFlow(LiveStudioControlsState())

    init {
        // Home's "Game Live" / "Camera Live" buttons pick the video source for the Live screen.
        viewModelScope.launch {
            // Main.immediate runs this eagerly inside the constructor, before properties declared further down
            // (uiState, ...) exist -> NullPointerException. Yield once so the constructor finishes first.
            kotlinx.coroutines.yield()
            var lastNonce = 0
            broadcastPrepService.draft.collect { d ->
                if (d.launchNonce != lastNonce) {
                    lastNonce = d.launchNonce
                    when (d.streamingMode) {
                        com.tgk.studio.domain.studio.BroadcastStreamingMode.SCREEN_GAME ->
                            selectVideoSource(VideoSourceKind.SCREEN_CAPTURE)
                        com.tgk.studio.domain.studio.BroadcastStreamingMode.CAMERA ->
                            selectVideoSource(
                                if (gamePrefs.getString("setup_source", "FRONT") == "BACK") VideoSourceKind.CAMERA_BACK
                                else VideoSourceKind.CAMERA_FRONT,
                            )
                        else -> Unit
                    }
                    // Stream Setup writes the output choice (16:9 / 9:16 / dual) into the same prefs.
                    _liveForm.value = loadLiveForm()
                }
            }
        }
        startThermalGuard()
        viewModelScope.launch {
            markerRecorder.markers.collect { list -> controls.update { it.copy(markersMs = list) } }
        }
        viewModelScope.launch {
            masterCapture.isRunningFlow.collect { running ->
                controls.update { it.copy(isMasterCaptureRunning = running) }
            }
        }
        viewModelScope.launch {
            kotlinx.coroutines.yield()
            var wasActive = false
            uiState.map { it.isStreamingLive }.distinctUntilChanged().collect { active ->
                if (active && !wasActive) {
                    markerRecorder.begin()
                } else if (!active && wasActive) {
                    saveMarkers()
                }
                wasActive = active
            }
        }
        startHealthSampler()
        startChatOverlayFeed()
        masterCapture.setVoicePreset(gamePrefs.getString("voice_preset", "CLEAR") ?: "CLEAR")
        masterCapture.setBlurredBackgroundEnabled(gamePrefs.getBoolean("blur_bg_9_16", false))
        masterCapture.setAudioDuckingEnabled(gamePrefs.getBoolean("audio_ducking", false))
        if (gamePrefs.getBoolean("game_portrait", false)) {
            controls.update { it.copy(gamePortrait = true) }
            masterCapture.setMasterPortrait(true)
        }
        // Restore the last chosen quality preset, or pick one that suits this phone on first run.
        viewModelScope.launch {
            kotlinx.coroutines.yield()
            val saved = gamePrefs.getString("quality_preset", null)
                ?.let { n -> QualityPreset.values().firstOrNull { it.name == n } }
            applyQualityPreset(saved ?: recommendedPreset, remember = saved != null)
        }
        // Restore last chosen game (if it is still installed).
        gamePrefs.getString("last_game_pkg", null)?.let { pkg ->
            runCatching {
                val pm = appContext.packageManager
                val label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                controls.update { it.copy(selectedGame = GameInfo(pkg, label, true)) }
            }
        }
    }


    private val mediaCombined = combine(
        controls,
        mediaEngine.lifecycleState,
        mediaEngine.telemetry,
        multiOutputEngine.snapshot,
        audioMixerEngine.state,
    ) { ctrl, mediaState, telemetry, multiSnap, audioState ->
        LiveStudioUiState(
            controls = ctrl,
            mediaState = mediaState,
            mediaTelemetry = telemetry,
            multiOutput = multiSnap,
            audio = audioState,
        )
    }

    val uiState: StateFlow<LiveStudioUiState> = combine(
        mediaCombined,
        sceneService.state,
        overlayService.layers,
        broadcastPrepService.draft,
        masterCapture.micLevelDbfs,
    ) { base, scenes, overlays, prep, micLevel ->
        base.copy(
            sceneState = scenes,
            overlayLayers = overlays,
            prepDraft = prep,
            micLevelDbfs = micLevel,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LiveStudioUiState(),
    )

    fun toggleCameraEnabled() {
        controls.update { it.copy(cameraEnabled = !it.cameraEnabled) }
    }

    fun flipCameraFacing() {
        val next = if (controls.value.selectedVideoSource == VideoSourceKind.CAMERA_FRONT) {
            VideoSourceKind.CAMERA_BACK
        } else {
            VideoSourceKind.CAMERA_FRONT
        }
        controls.update { it.copy(torchOn = false) }
        selectVideoSource(next)
    }

    fun toggleChatPanel() {
        controls.update { it.copy(showChatPanel = !it.showChatPanel) }
    }

    fun selectVideoSource(source: VideoSourceKind) {
        controls.update {
            it.copy(
                selectedVideoSource = source,
                cameraEnabled = true,
                statusNotice = null,
                skipGamePick = if (source == VideoSourceKind.SCREEN_CAPTURE) false else it.skipGamePick,
            )
        }
        viewModelScope.launch {
            // Go Live runs on the multi-output engine, so that is the one that owns the capture source.
            val res = multiOutputEngine.selectVideoSource(source)
            if (res is TgkResult.Failure) {
                controls.update { it.copy(statusNotice = res.error.userMessage) }
            }
            if (uiState.value.mediaState is StreamLifecycleState.Live) mediaEngine.switchVideoSource(source)
        }
    }

    /** Back camera is the default; the Stream Setup choice is remembered in the shared prefs. */
    fun preferredCameraBack(): Boolean = gamePrefs.getString("setup_source", "BACK") != "FRONT"

    /**
     * Screen / Camera pill on the LIVE launcher. Switching to Screen first stops a running camera preview, so Android's
     * screen-capture permission only appears when the person really starts (not while tapping the pill).
     */
    fun selectLauncherSource(source: VideoSourceKind) {
        viewModelScope.launch {
            val st = uiState.value
            if (source == VideoSourceKind.SCREEN_CAPTURE && st.isMasterRunning && !st.isStreamingLive) {
                previewController.stopPreviewCapture()
            }
            selectVideoSource(source)
        }
    }

    fun selectPreviewLayoutMode(mode: PreviewLayoutMode) {
        controls.update { it.copy(previewLayoutMode = mode) }
    }

    fun switchSceneLive(sceneId: String) {
        sceneService.switchActiveScene(sceneId)
        val scene = sceneService.state.value.scenes.firstOrNull { it.id == sceneId }
        if (scene != null) {
            selectOrientation(
                when (scene.orientation) {
                    OrientationProfile.PORTRAIT_9_16 -> OutputOrientation.PORTRAIT_9_16
                    OrientationProfile.LANDSCAPE_16_9 -> OutputOrientation.LANDSCAPE_16_9
                },
            )
        }
    }

    fun selectOrientation(orientation: OutputOrientation) {
        controls.update {
            it.copy(
                orientation = orientation,
                resolution = OutputResolution.defaultFor(orientation),
            )
        }
    }

    /** A preset that suits this phone: small-RAM phones get 540p/720p30, 8 GB and bigger get 1080p30. */
    val recommendedPreset: QualityPreset by lazy {
        val am = appContext.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val gb = info.totalMem / (1024.0 * 1024.0 * 1024.0)
        when {
            gb <= 4.5 -> QualityPreset.LIGHT_540P30
            gb <= 6.5 -> QualityPreset.MID_720P30
            // 8 GB phones report ~7.3-7.8 GB: they get sharp 1080p30 (720p looks poor for gameplay streams).
            gb <= 11.5 -> QualityPreset.SAFE_1080P30
            else -> QualityPreset.HD_1080P30
        }
    }

    fun applyQualityPreset(preset: QualityPreset, remember: Boolean = true) {
        if (remember) gamePrefs.edit().putString("quality_preset", preset.name).apply()
        val portrait = controls.value.orientation == OutputOrientation.PORTRAIT_9_16
        val resolution = when (preset.shortHeight) {
            540 -> if (portrait) OutputResolution.SD_540P_PORTRAIT else OutputResolution.SD_540P_LANDSCAPE
            720 -> if (portrait) OutputResolution.HD_720P_PORTRAIT else OutputResolution.HD_720P_LANDSCAPE
            else -> if (portrait) OutputResolution.FHD_1080P_PORTRAIT else OutputResolution.FHD_1080P_LANDSCAPE
        }
        controls.update { it.copy(resolution = resolution, fps = preset.fps, bitrateKbps = preset.bitrateKbps) }
        // Size the master capture to the chosen quality (saves huge RAM & GPU on 540p/720p vs always allocating 1080p).
        masterCapture.setMasterSizeHint(
            maxOf(resolution.width, resolution.height),
            minOf(resolution.width, resolution.height),
        )
        applyProfileToOutputs()
    }

    fun selectResolution(resolution: OutputResolution) {
        controls.update { it.copy(resolution = resolution) }
        masterCapture.setMasterSizeHint(
            maxOf(resolution.width, resolution.height),
            minOf(resolution.width, resolution.height),
        )
        applyProfileToOutputs()
    }

    fun selectFps(fps: Int) {
        controls.update { it.copy(fps = fps.coerceIn(15, 60)) }
        applyProfileToOutputs()
    }

    fun selectBitrateKbps(bitrateKbps: Int) {
        controls.update { it.copy(bitrateKbps = bitrateKbps.coerceIn(1000, 15000)) }
        applyProfileToOutputs()
    }

    /** Pushes the chosen resolution/fps/bitrate into the real (network) destinations; applies on the next Go Live. */
    private fun applyProfileToOutputs() {
        viewModelScope.launch {
            val c = controls.value
            val snap = uiState.value
            val live = snap.isStreamingLive
            if (live) {
                controls.update { it.copy(statusNotice = TgkI18n.t("Stream is running. The new quality setting applies from the next Go Live.", "Stream chal rahi hai. Quality ka naya setting agle Go Live se lagega.")) }
                return@launch
            }
            snap.multiOutput.destinations
                .filter { it.adapterKey != RecordingPaths.ADAPTER_KEY }
                .forEach { d ->
                    val portrait = d.profile.orientation == OutputOrientation.PORTRAIT_9_16
                    val w = if (portrait) minOf(c.resolution.width, c.resolution.height) else maxOf(c.resolution.width, c.resolution.height)
                    val h = if (portrait) maxOf(c.resolution.width, c.resolution.height) else minOf(c.resolution.width, c.resolution.height)
                    multiOutputEngine.updateDestinationProfile(
                        d.id,
                        d.profile.copy(resolution = OutputResolution(w, h), fps = c.fps, videoBitrateBps = c.bitrateKbps * 1_000),
                    )
                }
        }
    }

    fun selectMicrophone(deviceId: String) {
        val res = audioMixerEngine.selectMicrophone(deviceId)
        if (res is TgkResult.Failure) {
            controls.update { it.copy(statusNotice = res.error.userMessage) }
        }
    }

    private val _voicePreset = kotlinx.coroutines.flow.MutableStateFlow(gamePrefs.getString("voice_preset", "CLEAR") ?: "CLEAR")

    /** "OFF", "CLEAR", "STUDIO" or "LOUD": how the microphone is polished before it goes live. */
    val voicePreset: kotlinx.coroutines.flow.StateFlow<String> = _voicePreset

    fun setVoicePreset(name: String) {
        _voicePreset.value = name
        gamePrefs.edit().putString("voice_preset", name).apply()
        masterCapture.setVoicePreset(name)
    }

    private val _audioDucking = kotlinx.coroutines.flow.MutableStateFlow(gamePrefs.getBoolean("audio_ducking", false))

    /** Smart Audio Ducking (-8 dB game audio while speaking into mic). */
    val audioDucking: kotlinx.coroutines.flow.StateFlow<Boolean> = _audioDucking

    fun setAudioDucking(on: Boolean) {
        _audioDucking.value = on
        gamePrefs.edit().putBoolean("audio_ducking", on).apply()
        masterCapture.setAudioDuckingEnabled(on)
    }

    private val _blurBgEnabled = kotlinx.coroutines.flow.MutableStateFlow(gamePrefs.getBoolean("blur_bg_9_16", false))

    /** Soft blurred game background behind horizontal game boxes in 9:16 Short Lives. */
    val blurBgEnabled: kotlinx.coroutines.flow.StateFlow<Boolean> = _blurBgEnabled

    fun setBlurBg(on: Boolean) {
        _blurBgEnabled.value = on
        gamePrefs.edit().putBoolean("blur_bg_9_16", on).apply()
        masterCapture.setBlurredBackgroundEnabled(on)
    }

    fun setMicVolume(volumePercent: Int) {
        audioMixerEngine.setBusVolume(AudioStudioState.BUS_MICROPHONE, volumePercent)
        masterCapture.setMicVolumePercent(volumePercent)
    }

    fun setGameAudioVolume(volumePercent: Int) {
        audioMixerEngine.setBusVolume(AudioStudioState.BUS_INTERNAL_AUDIO, volumePercent)
        masterCapture.setGameVolumePercent(volumePercent)
    }

    fun setNoiseSuppression(on: Boolean) {
        audioMixerEngine.updateBusDsp(AudioStudioState.BUS_MICROPHONE) { it.copy(noiseSuppressionEnabled = on) }
    }

    fun setAvSync(ms: Int) = audioMixerEngine.setAvSyncOffsetMs(ms)

    fun setMonitoring(on: Boolean) {
        val res = audioMixerEngine.setMonitoringEnabled(on)
        if (res is TgkResult.Failure) controls.update { it.copy(statusNotice = res.error.userMessage) }
    }

    /** One-tap marker at the current live/recording time. */
    val twitchState: kotlinx.coroutines.flow.StateFlow<TwitchChatState> get() = twitchChat.state

    /** The channel typed last time (so the field is pre-filled). */
    fun savedTwitchChannel(): String = gamePrefs.getString("lf_twitch_channel", "").orEmpty()

    fun connectTwitchChat(channel: String) {
        val clean = channel.trim().removePrefix("#")
        gamePrefs.edit().putString("lf_twitch_channel", clean).apply()
        twitchChat.connect(clean)
    }

    fun disconnectTwitchChat() = twitchChat.disconnect()

    fun addMarker() {
        val s = uiState.value
        if (!s.isStreamingLive) {
            controls.update { it.copy(statusNotice = TgkI18n.t("Markers work while live.", "Marker live ke dauran lagta hai.")) }
            return
        }
        val elapsed = markerRecorder.add()
        controls.update {
            it.copy(
                statusNotice = TgkI18n.t("Marker added at ${StreamMarkers.formatElapsed(elapsed)}", "Marker laga: ${StreamMarkers.formatElapsed(elapsed)}"),
            )
        }
    }

    private fun saveMarkers() {
        val list = controls.value.markersMs
        if (list.isEmpty()) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val f = markerRecorder.save()
            controls.update {
                it.copy(
                    statusNotice = if (f != null)
                        TgkI18n.t("${list.size} markers saved: ${f.name}", "${list.size} marker save hue: ${f.name}")
                    else it.statusNotice,
                )
            }
        }
    }

    fun toggleTorch() {
        val want = !controls.value.torchOn
        val ok = masterCapture.setTorch(want)
        controls.update {
            it.copy(
                torchOn = ok && want,
                statusNotice = if (!ok) TgkI18n.t("Flash is only available on the back camera.", "Flash sirf back camera par chalta hai.") else it.statusNotice,
            )
        }
    }

    fun toggleMicMute() {
        val current = uiState.value.audio.inputBuses
            .firstOrNull { it.busId == AudioStudioState.BUS_MICROPHONE }
            ?.isMuted ?: false
        audioMixerEngine.setBusMuted(AudioStudioState.BUS_MICROPHONE, !current)
        masterCapture.setMicMuted(!current)
    }

    fun toggleStreaming() {
        viewModelScope.launch {
            if (uiState.value.isStreamingLive) {
                // Stop only network outputs; a running local MP4 recording keeps going until "Stop REC".
                uiState.value.multiOutput.destinations
                    .filter { it.adapterKey != RecordingPaths.ADAPTER_KEY }
                    .forEach { multiOutputEngine.stopOutput(it.id, "user_stopped_from_live_studio") }
                mediaEngine.stopSession("user_stopped_from_live_studio")
                accountLive.finish()
                controls.update { it.copy(statusNotice = "Broadcast stopped cleanly.") }
            } else {
                if (needsGamePick()) {
                    openGamePicker(GamePendingAction.START_STREAM)
                    return@launch
                }
                val selectedDestinations = uiState.value.multiOutput.destinations.filter { it.selectedForBatchStart }
                if (selectedDestinations.isEmpty()) {
                    controls.update {
                        it.copy(
                            statusNotice = "Add and select at least one YouTube, Facebook Live, or Custom RTMP destination in Multi-Stream before going live.",
                        )
                    }
                    return@launch
                }
                val results = multiOutputEngine.startAllSelected()
                val failures = results.values.filterIsInstance<TgkResult.Failure>()
                if (failures.isNotEmpty()) {
                    controls.update {
                        it.copy(statusNotice = failures.first().error.userMessage)
                    }
                } else {
                    controls.update { it.copy(statusNotice = null) }
                    launchSelectedGame()
                }
            }
        }
    }

    // ---- Real preview ----
    fun startPreview() {
        viewModelScope.launch {
            val guard = ramGuardBeforeLive(controls.value)
            guard.notice?.let { msg -> controls.update { it.copy(statusNotice = msg) } }
            masterCapture.setMasterSizeHint(maxOf(guard.width, guard.height), minOf(guard.width, guard.height))
            val res = previewController.startPreviewCapture()
            if (res is TgkResult.Failure) controls.update { it.copy(statusNotice = res.error.userMessage) }
        }
    }

    /** Pre-live check: starts the capture, then opens the chosen game; the floating panel's eye shows what viewers will get. */
    fun startGamePreview() {
        viewModelScope.launch {
            val guard = ramGuardBeforeLive(controls.value)
            guard.notice?.let { msg -> controls.update { it.copy(statusNotice = msg) } }
            masterCapture.setMasterSizeHint(maxOf(guard.width, guard.height), minOf(guard.width, guard.height))
            val res = previewController.startPreviewCapture()
            if (res is TgkResult.Failure) controls.update { it.copy(statusNotice = res.error.userMessage) } else launchSelectedGame()
        }
    }

    fun stopPreview() {
        viewModelScope.launch { previewController.stopPreviewCapture() }
    }

    // ---- Overlay editing (Prism-style: select, drag, pinch/rotate on the preview; layers are drawn into the stream) ----
    fun selectOverlay(id: String?) {
        rawDragX = null
        rawDragY = null
        controls.update { it.copy(selectedOverlayId = id) }
    }

    val canUndoOverlay: kotlinx.coroutines.flow.StateFlow<Boolean> get() = overlayService.canUndo
    val canRedoOverlay: kotlinx.coroutines.flow.StateFlow<Boolean> get() = overlayService.canRedo

    fun undoOverlay() {
        if (overlayService.undo()) {
            // The selected layer may no longer exist after undoing an add.
            val sel = controls.value.selectedOverlayId
            if (sel != null && overlayService.layers.value.none { it.id == sel }) selectOverlay(null)
        }
    }

    fun redoOverlay() {
        overlayService.redo()
    }

    fun updateOverlay(id: String, transform: (OverlayLayerModel) -> OverlayLayerModel) {
        overlayService.updateLayer(id, transform)
    }

    /** Edits a layer on both canvases at once (a no-op on a canvas that does not have it). */
    fun updateOverlayBothCanvases(id: String, transform: (OverlayLayerModel) -> OverlayLayerModel) {
        overlayService.updateOnBothCanvases(id, transform)
    }

    /** Padlock on the canvas: flips the lock and selects the layer so it can be moved right away. */
    fun toggleOverlayLock(id: String) {
        overlayService.updateLayer(id) { it.copy(locked = !it.locked) }
        selectOverlay(id)
    }

    fun removeOverlay(id: String) {
        if (id == com.tgk.studio.domain.studio.SCREEN_LAYER_ID) {
            controls.update { it.copy(statusNotice = TgkI18n.t("Screen capture cannot be deleted. You can hide it (switch) or use Fit/Fill.", "Screen capture delete nahi hota. Isko chhupa sakte ho (switch) ya Fit/Fill kar sakte ho.")) }
            return
        }
        overlayService.removeLayer(id)
        if (controls.value.selectedOverlayId == id) selectOverlay(null)
    }

    // Unsnapped position of the layer being dragged, so the centre snap is not "sticky" for slow drags.
    private var rawDragX: Float? = null
    private var rawDragY: Float? = null

    /** Which output layout (16:9 or 9:16) the scene editor is changing. */
    val editingCanvas: StateFlow<com.tgk.studio.domain.studio.OverlayCanvas> = overlayService.editingCanvas

    fun setEditingCanvas(canvas: com.tgk.studio.domain.studio.OverlayCanvas) {
        overlayService.setEditingCanvas(canvas)
        selectOverlay(null)
    }

    /** Copies this canvas's layout to the other one (same pixel sizes and centres, new layer ids). */
    fun copyLayoutToOtherCanvas() {
        overlayService.copyEditingLayoutToOtherCanvas { "ov-${UUID.randomUUID().toString().substring(0, 6)}" }
        controls.update { it.copy(statusNotice = TgkI18n.t("Layout copied to the other canvas. Go there to adjust it.", "Layout dusre canvas me copy ho gaya. Wahan jaake adjust karo.")) }
    }

    fun endOverlayGesture() {
        rawDragX = null
        rawDragY = null
        controls.update { it.copy(snapGuideVertical = false, snapGuideHorizontal = false) }
    }

    /** Applies a drag/pinch/rotate gesture (deltas in % of frame) to the selected layer, scaling around its centre. */
    fun transformSelectedOverlay(dxPercent: Float, dyPercent: Float, zoom: Float, rotationDeg: Float) {
        val id = controls.value.selectedOverlayId ?: return
        var guideV = false
        var guideH = false
        overlayService.updateLayer(id) { l ->
            if (l.locked) return@updateLayer l
            val oldW = l.widthPercent * l.scale
            val oldH = l.heightPercent * l.scale
            val newScale = (l.scale * zoom).coerceIn(0.25f, 2.5f)
            val newW = l.widthPercent * newScale
            val newH = l.heightPercent * newScale
            val rawX = (rawDragX ?: l.positionXPercent) + dxPercent - (newW - oldW) / 2f
            val rawY = (rawDragY ?: l.positionYPercent) + dyPercent - (newH - oldH) / 2f
            rawDragX = rawX
            rawDragY = rawY
            var x = rawX
            var y = rawY
            if (kotlin.math.abs(rawX + newW / 2f - 50f) < SNAP_PERCENT) { x = 50f - newW / 2f; guideV = true }
            if (kotlin.math.abs(rawY + newH / 2f - 50f) < SNAP_PERCENT) { y = 50f - newH / 2f; guideH = true }
            l.copy(
                positionXPercent = x,
                positionYPercent = y,
                scale = newScale,
                rotationDegrees = ((l.rotationDegrees + rotationDeg).coerceIn(-180f, 180f)),
            )
        }
        controls.update { it.copy(snapGuideVertical = guideV, snapGuideHorizontal = guideH) }
    }

    // ---- Login se Go Live (no stream key) ----
    val accountLiveState: StateFlow<AccountLiveUiState> = accountLive.state
    val liveSummary: StateFlow<LiveSummary?> = accountLive.summary
    val liveViewers: StateFlow<Map<String, Long>> = accountLive.viewers

    // Prism-like: the Go Live choices (channel, title, privacy, 9:16) are remembered for the next live.
    private fun loadLiveForm(): GoLiveForm = GoLiveForm(
        selectedKeys = gamePrefs.getStringSet("lf_keys", emptySet()).orEmpty().toSet(),
        title = gamePrefs.getString("lf_title", "").orEmpty(),
        privacy = runCatching {
            com.tgk.studio.domain.platform.BroadcastPrivacy.valueOf(gamePrefs.getString("lf_privacy", "PUBLIC").orEmpty())
        }.getOrDefault(com.tgk.studio.domain.platform.BroadcastPrivacy.PUBLIC),
        alsoVertical = gamePrefs.getBoolean("lf_vertical", false),
        portraitOnly = gamePrefs.getBoolean("lf_portrait_only", false),
        madeForKids = gamePrefs.getBoolean("lf_kids", false),
        lowLatency = gamePrefs.getBoolean("lf_lowlat", true),
        dvr = gamePrefs.getBoolean("lf_dvr2", false),
        description = gamePrefs.getString("lf_desc", "").orEmpty(),
        thumbnailPath = gamePrefs.getString("lf_thumb", null)?.takeIf { java.io.File(it).exists() },
    )

    private fun saveLiveForm(f: GoLiveForm) {
        gamePrefs.edit()
            .putStringSet("lf_keys", f.selectedKeys)
            .putString("lf_title", f.title)
            .putString("lf_privacy", f.privacy.name)
            .putBoolean("lf_vertical", f.alsoVertical)
            .putBoolean("lf_portrait_only", f.portraitOnly)
            .putBoolean("lf_kids", f.madeForKids)
            .putBoolean("lf_lowlat", f.lowLatency)
            .putBoolean("lf_dvr2", f.dvr)
            .putString("lf_desc", f.description)
            .putString("lf_thumb", f.thumbnailPath)
            .apply()
    }

    private val _liveForm = MutableStateFlow(loadLiveForm())
    val liveForm: StateFlow<GoLiveForm> = _liveForm

    private fun updateLiveForm(transform: (GoLiveForm) -> GoLiveForm) {
        _liveForm.update(transform)
        saveLiveForm(_liveForm.value)
    }

    fun refreshLiveAccounts() {
        viewModelScope.launch {
            runCatching { accountLive.refreshAccounts() }
            // Pre-select the only account so first-time users can just press Go Live.
            val accounts = accountLive.state.value.accounts
            // Drop remembered channels that are no longer logged in, then pre-select the only one left.
            val valid = accounts.map { it.formKey() }.toSet()
            var kept = _liveForm.value.selectedKeys.intersect(valid)
            if (kept.isEmpty() && accounts.size == 1) kept = setOf(accounts.first().formKey())
            if (kept != _liveForm.value.selectedKeys) updateLiveForm { it.copy(selectedKeys = kept) }
        }
    }

    /** Flips one channel between 16:9 and 9:16 (shown on its card when several channels are chosen). */
    fun toggleChannelPortrait(option: LiveAccountOption) {
        val key = option.formKey()
        updateLiveForm { it.copy(portraitKeys = if (key in it.portraitKeys) it.portraitKeys - key else it.portraitKeys + key) }
    }

    fun toggleLiveAccount(option: LiveAccountOption) {
        updateLiveForm {
            val key = option.formKey()
            it.copy(selectedKeys = if (key in it.selectedKeys) it.selectedKeys - key else it.selectedKeys + key)
        }
        // Two or more channels at once: one picture size for all (16:9 or 9:16), no dual 16:9 + 9:16.
        val f = _liveForm.value
        if (f.selectedKeys.size > 1 && f.alsoVertical) {
            updateLiveForm { it.copy(alsoVertical = false) }
            controls.update { it.copy(statusNotice = MULTI_CHANNEL_NOTICE) }
        }
    }

    fun setLiveTitle(title: String) = updateLiveForm { it.copy(title = title.take(95)) }

    fun setLiveMadeForKids(on: Boolean) = updateLiveForm { it.copy(madeForKids = on) }
    fun setLiveLowLatency(on: Boolean) = updateLiveForm { it.copy(lowLatency = on) }
    fun setLiveDvr(on: Boolean) = updateLiveForm { it.copy(dvr = on) }
    fun setLiveDescription(text: String) = updateLiveForm { it.copy(description = text.take(1000)) }

    fun clearLiveThumbnail() = updateLiveForm { it.copy(thumbnailPath = null) }

    /** Copies the picked image into app storage as a <=1280px JPEG (YouTube accepts up to 2 MB). */
    fun setLiveThumbnail(uri: android.net.Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val path = runCatching {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                appContext.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 1280) sample *= 2
                val bmp = appContext.contentResolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return@runCatching null
                val dir = java.io.File(appContext.filesDir, "thumbs").apply { mkdirs() }
                val out = java.io.File(dir, "live_thumb_${System.currentTimeMillis()}.jpg")
                var quality = 88
                do {
                    out.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, it) }
                    quality -= 10
                } while (out.length() > 1_900_000L && quality > 30)
                dir.listFiles()?.filter { it != out }?.forEach { it.delete() }
                out.absolutePath
            }.getOrNull()
            if (path == null) {
                controls.update { it.copy(statusNotice = TgkI18n.t("Could not load the thumbnail, choose another image.", "Thumbnail load nahi hua, dusri image chuno.")) }
            } else {
                updateLiveForm { it.copy(thumbnailPath = path) }
            }
        }
    }

    fun setLivePrivacy(privacy: com.tgk.studio.domain.platform.BroadcastPrivacy) = updateLiveForm { it.copy(privacy = privacy) }

    private var dualEncoderReport: com.tgk.studio.domain.multioutput.ConcurrentEncoderPreflightReport? = null

    /** Which outputs go live: 16:9 only, 9:16 only, or both at once (Screen settings > Broadcast aspect ratio). */
    fun setLiveOutputs(landscape: Boolean, portrait: Boolean) {
        val both = landscape && portrait
        if (both && _liveForm.value.selectedKeys.size > 1) {
            updateLiveForm { it.copy(alsoVertical = false, portraitOnly = false) }
            controls.update { it.copy(statusNotice = MULTI_CHANNEL_NOTICE) }
            return
        }
        updateLiveForm { it.copy(alsoVertical = both, portraitOnly = portrait && !landscape) }
    }

    fun setLiveAlsoVertical(on: Boolean) {
        if (on && _liveForm.value.selectedKeys.size > 1) {
            controls.update { it.copy(statusNotice = MULTI_CHANNEL_NOTICE) }
            return
        }
        updateLiveForm { it.copy(alsoVertical = on, portraitOnly = false) }
    }

    private val MULTI_CHANNEL_NOTICE: String
        get() = TgkI18n.t(
            "With 2 or more channels each channel goes live in one size. Tap the 16:9 / 9:16 chip on a channel to change it.",
            "2 ya zyada channel par har channel ek hi size me live jata hai. Channel ke 16:9 / 9:16 chip se badlo.",
        )

    fun goLiveWithAccounts() {
        viewModelScope.launch {
            val form = _liveForm.value
            val chosen = accountLive.state.value.accounts.filter { it.formKey() in form.selectedKeys }
            if (chosen.isEmpty()) {
                controls.update { it.copy(statusNotice = TgkI18n.t("Choose a channel/page above first (login is in Settings > Accounts).", "Pehle upar se channel/page chuno (login Settings > Accounts me hota hai).")) }
                return@launch
            }
            if (needsGamePick()) {
                openGamePicker(GamePendingAction.START_ACCOUNT_LIVE)
                return@launch
            }
            // 16:9 + 9:16 together needs two real hardware encoders: test it on this phone first (result is remembered).
            val portraitOnly = form.portraitOnly
            var alsoVertical = form.alsoVertical && !portraitOnly && chosen.size <= 1
            var dualNotice: String? = if (chosen.size > 1 && form.alsoVertical && !portraitOnly) MULTI_CHANNEL_NOTICE else null
            if (alsoVertical) {
                val report = dualEncoderReport ?: encoderPreflight.testConcurrentHardwareEncoders(2).also { dualEncoderReport = it }
                if (!report.supportsDualOrientation) {
                    alsoVertical = false
                    updateLiveForm { it.copy(alsoVertical = false) }
                    dualNotice = TgkI18n.t("This phone cannot run 16:9 and 9:16 together (encoder limit). Going live in 16:9 only.", "Is phone par 16:9 aur 9:16 ek saath nahi chal sakte (encoder limit). Sirf 16:9 me live ja raha hu.")
                    controls.update { it.copy(statusNotice = dualNotice) }
                }
            }
            // Channels in different sizes (some 16:9, some 9:16) also need two hardware encoders.
            var portraitKeys = if (chosen.size > 1 && !portraitOnly) form.portraitKeys.intersect(chosen.map { it.formKey() }.toSet()) else emptySet()
            if (portraitKeys.isNotEmpty() && portraitKeys.size < chosen.size) {
                val report = dualEncoderReport ?: encoderPreflight.testConcurrentHardwareEncoders(2).also { dualEncoderReport = it }
                if (!report.supportsDualOrientation) {
                    portraitKeys = emptySet()
                    dualNotice = TgkI18n.t("This phone cannot run 16:9 and 9:16 together (encoder limit). All channels go live in 16:9.", "Is phone par 16:9 aur 9:16 ek saath nahi chal sakte (encoder limit). Sab channel 16:9 me live honge.")
                    controls.update { it.copy(statusNotice = dualNotice) }
                }
            }
            // RAM guard & Shizuku Focus clean FIRST so masterCapture allocates the lighter size right from frame 1!
            val c = controls.value
            val guard = ramGuardBeforeLive(c)
            guard.notice?.let { n -> controls.update { it.copy(statusNotice = n) } }
            masterCapture.setMasterSizeHint(maxOf(guard.width, guard.height), minOf(guard.width, guard.height))
            // Capture permissions next, so we never create an empty broadcast on YouTube/Facebook for nothing.
            val capture = masterCapture.ensureStarted()
            if (capture is TgkResult.Failure) {
                controls.update { it.copy(statusNotice = capture.error.userMessage) }
                return@launch
            }
            val res = accountLive.start(
                selected = chosen,
                title = form.title,
                description = form.description,
                thumbnailPath = form.thumbnailPath,
                privacy = form.privacy,
                alsoVertical = alsoVertical,
                portraitOnly = portraitOnly,
                portraitKeys = portraitKeys,
                madeForKids = form.madeForKids,
                lowLatency = form.lowLatency,
                enableDvr = form.dvr,
                width = guard.width,
                height = guard.height,
                fps = guard.fps,
                bitrateKbps = guard.bitrateKbps,
            )
            when (res) {
                is TgkResult.Failure -> controls.update { it.copy(statusNotice = res.error.userMessage) }
                is TgkResult.Success -> {
                    controls.update { it.copy(statusNotice = guard.notice ?: dualNotice) }
                    launchSelectedGame()
                }
            }
        }
    }

    fun stopAccountLive() {
        viewModelScope.launch {
            uiState.value.multiOutput.destinations
                .filter { it.adapterKey != RecordingPaths.ADAPTER_KEY }
                .forEach { multiOutputEngine.stopOutput(it.id, "user_stopped_from_live_studio") }
            accountLive.finish()
            controls.update { it.copy(statusNotice = TgkI18n.t("Live ended (broadcast finished).", "Live band kar diya (broadcast end).")) }
        }
    }

    // ---- Thermal auto-quality ----
    /** Shows/hides the viewer chat box on the video (a normal layer, so Scene edit moves it per canvas). */
    fun setChatOnVideo(on: Boolean) {
        controls.update { it.copy(chatOnVideo = on) }
        gamePrefs.edit().putBoolean("chat_on_video", on).apply()
        val has = overlayService.layouts.value.landscape.any { it.id == CHAT_ID }
        if (on && !has) {
            val text = chatOverlayText()
            fun layer(x: Float, y: Float, w: Float, h: Float) = OverlayLayerModel(
                id = CHAT_ID,
                title = "Live chat",
                mediaType = com.tgk.studio.domain.studio.OverlayMediaType.CHAT,
                textContent = text,
                positionXPercent = x, positionYPercent = y,
                widthPercent = w, heightPercent = h,
            )
            overlayService.upsertOnBothCanvases(layer(1.5f, 44f, 30f, 52f), layer(3f, 69f, 94f, 27f))
        } else {
            overlayService.updateOnBothCanvases(CHAT_ID) { it.copy(visible = on) }
        }
    }

    private fun chatOverlayText(): String =
        interactionManager.state.value.chatMessages.filter { !it.isRemovedByModeration }.takeLast(6)
            .joinToString("\n") { it.authorName.take(18).replace('\t', ' ') + "\t" + it.text.take(90).replace('\n', ' ') }

    private fun startChatOverlayFeed() {
        controls.update { it.copy(chatOnVideo = gamePrefs.getBoolean("chat_on_video", false)) }
        viewModelScope.launch {
            interactionManager.state
                .map { st -> st.chatMessages.filter { !it.isRemovedByModeration }.takeLast(6).joinToString("\n") { it.authorName.take(18).replace('\t', ' ') + "\t" + it.text.take(90).replace('\n', ' ') } }
                .distinctUntilChanged()
                .collect { text ->
                    if (controls.value.chatOnVideo) overlayService.updateOnBothCanvases(CHAT_ID) { it.copy(textContent = text) }
                }
        }
    }

    fun setAutoQuality(on: Boolean) {
        controls.update { it.copy(autoQuality = on) }
        gamePrefs.edit().putBoolean("auto_quality", on).apply()
        if (!on) viewModelScope.launch { applyBitrateScale(100) }
    }

    private suspend fun applyBitrateScale(percent: Int) {
        controls.update { it.copy(autoQualityPercent = percent) }
        runCatching { multiOutputEngine.setLiveBitrateScalePercent(percent) }
    }

    /** Checks the phone temperature while live: steps the bitrate down fast when hot, back up slowly when cool. */
    /** One reading every 2 s while live: total outgoing bitrate (Mbps), measured fps and battery temperature. */
    data class HealthSample(
        val bitrateMbps: List<Float> = emptyList(),
        val targetMbps: Float = 0f,
        val fps: Int = 0,
        val tempC: Float? = null,
    )

    private val _healthSample = kotlinx.coroutines.flow.MutableStateFlow(HealthSample())
    val healthSample: StateFlow<HealthSample> = _healthSample

    fun toggleChatPin(id: String) = interactionManager.toggleHighlightMessage(id)
    fun hideChatMessage(id: String) = interactionManager.hideMessageLocally(id)

    private fun startHealthSampler() {
        viewModelScope.launch {
            kotlinx.coroutines.yield()
            var lastFrames = 0L
            var lastAt = 0L
            while (true) {
                val ui = uiState.value
                if (!ui.isStreamingLive) {
                    if (_healthSample.value.bitrateMbps.isNotEmpty()) _healthSample.value = HealthSample()
                    lastFrames = 0L; lastAt = 0L
                } else {
                    val live = ui.multiOutput.telemetry.filterKeys { it !in ui.localRecordingIds }.values
                    val bps = live.sumOf { it.currentBandwidthBps }
                    val target = live.sumOf { it.targetBitrateBps }
                    val frames = live.maxOfOrNull { it.framesSent } ?: 0L
                    val now = System.currentTimeMillis()
                    val fps = if (lastAt > 0L && now > lastAt && frames >= lastFrames) ((frames - lastFrames) * 1000L / (now - lastAt)).toInt() else 0
                    lastFrames = frames; lastAt = now
                    val temp = appContext.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                        ?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it > 0 }?.let { it / 10f }
                    _healthSample.update {
                        it.copy(
                            bitrateMbps = (it.bitrateMbps + bps / 1_000_000f).takeLast(60),
                            targetMbps = target / 1_000_000f,
                            fps = if (fps > 0) fps else it.fps,
                            tempC = temp,
                        )
                    }
                }
                kotlinx.coroutines.delay(2_000L)
            }
        }
    }

    private fun startThermalGuard() {
        controls.update { it.copy(autoQuality = gamePrefs.getBoolean("auto_quality", true)) }
        viewModelScope.launch {
            var coolReadings = 0
            var lastDropped = 0L
            var lastSent = 0L
            val abr = com.tgk.studio.domain.multioutput.AdaptiveBitrateController(
                config = com.tgk.studio.domain.multioutput.AdaptiveBitrateConfig(minBitrateBps = 4_000_000, maxBitrateBps = 10_000_000),
                initialBitrateBps = 10_000_000,
            )
            while (true) {
                kotlinx.coroutines.delay(10_000L)
                val live = uiState.value.multiOutput.statuses.values.any { it is OutputConnectionStatus.Live }
                val current = controls.value.autoQualityPercent
                if (!live || !controls.value.autoQuality) {
                    if (current != 100) applyBitrateScale(100)
                    coolReadings = 0
                    abr.reset(10_000_000)
                    lastDropped = 0L
                    lastSent = 0L
                    continue
                }
                // Network: real dropped-frame rate since the last check (1 unit = 0.01%, so 10_000_000 = 100% bitrate).
                val tel = uiState.value.multiOutput.telemetry.values
                val dropped = tel.sumOf { it.droppedFrames }
                val sent = tel.sumOf { it.framesSent }
                val dDrop = (dropped - lastDropped).coerceAtLeast(0L)
                val dTotal = (dropped + sent - lastDropped - lastSent).coerceAtLeast(0L)
                lastDropped = dropped
                lastSent = sent
                val dropPct = if (dTotal > 0L) dDrop * 100.0 / dTotal else 0.0
                val abrPercent = abr.evaluateSample(dropPct, 0L, 100).targetBitrateBps / 100_000
                var thermalPercent = 100
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    val pm = appContext.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
                    thermalPercent = when (pm?.currentThermalStatus) {
                        android.os.PowerManager.THERMAL_STATUS_MODERATE -> 75
                        android.os.PowerManager.THERMAL_STATUS_SEVERE -> 55
                        android.os.PowerManager.THERMAL_STATUS_CRITICAL,
                        android.os.PowerManager.THERMAL_STATUS_EMERGENCY,
                        android.os.PowerManager.THERMAL_STATUS_SHUTDOWN,
                        -> 40
                        else -> 100
                    }
                }
                val wanted = minOf(thermalPercent, abrPercent)
                val why = if (abrPercent < thermalPercent) TgkI18n.t("the network is weak", "net kamzor hai") else TgkI18n.t("the phone is hot", "phone garam hai")
                if (wanted < current) {
                    coolReadings = 0
                    applyBitrateScale(wanted)
                    controls.update { it.copy(statusNotice = TgkI18n.t("Auto quality: $why, bitrate set to $wanted% so the stream does not break.", "Auto quality: $why, bitrate $wanted% kar diya taaki stream na tute.")) }
                } else if (wanted > current) {
                    coolReadings++
                    if (coolReadings >= 3) {
                        coolReadings = 0
                        applyBitrateScale(wanted)
                        controls.update { it.copy(statusNotice = TgkI18n.t("Auto quality: all good, bitrate back to $wanted%.", "Auto quality: sab theek, bitrate wapas $wanted%.")) }
                    }
                } else {
                    coolReadings = 0
                }
            }
        }
    }

    // ---- Facecam ----
    /** Turns the facecam on/off. It is a normal overlay layer (id ov-facecam), so Scene edit places it per canvas. */
    fun setFacecam(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                when (val res = masterCapture.setFacecamEnabled(true)) {
                    is TgkResult.Failure -> {
                        controls.update { it.copy(facecamOn = false, statusNotice = res.error.userMessage) }
                        return@launch
                    }
                    is TgkResult.Success -> Unit
                }
                masterCapture.setFacecamLook(controls.value.facecamRotation, controls.value.facecamMirror)
                val has = overlayService.layouts.value.landscape.any { it.id == FACECAM_ID }
                if (has) {
                    overlayService.updateOnBothCanvases(FACECAM_ID) { it.copy(visible = true, locked = false) }
                } else {
                    overlayService.upsertOnBothCanvases(
                        OverlayLayerModel(
                            id = FACECAM_ID,
                            title = "Facecam",
                            mediaType = com.tgk.studio.domain.studio.OverlayMediaType.FACECAM,
                            positionXPercent = 72f,
                            positionYPercent = 60f,
                            widthPercent = 24f,
                            heightPercent = 36f,
                        ),
                        OverlayLayerModel(
                            id = FACECAM_ID,
                            title = "Facecam",
                            mediaType = com.tgk.studio.domain.studio.OverlayMediaType.FACECAM,
                            positionXPercent = 56f,
                            positionYPercent = 68f,
                            widthPercent = 40f,
                            heightPercent = 17f,
                        ),
                    )
                }
                controls.update {
                    it.copy(
                        facecamOn = true,
                        statusNotice = TgkI18n.t("Facecam is on. Drag/resize it in Scene edit. If it looks upside down or tilted, tap Rotate.", "Facecam ON. Scene edit me drag/resize karke jagah set karo. Ulta/tedha dikhe to Rotate dabao."),
                    )
                }
            } else {
                masterCapture.setFacecamEnabled(false)
                overlayService.updateOnBothCanvases(FACECAM_ID) { it.copy(visible = false) }
                controls.update { it.copy(facecamOn = false) }
            }
        }
    }

    fun rotateFacecam() {
        val next = (controls.value.facecamRotation + 90) % 360
        controls.update { it.copy(facecamRotation = next) }
        masterCapture.setFacecamLook(next, controls.value.facecamMirror)
    }

    fun toggleFacecamMirror() {
        val next = !controls.value.facecamMirror
        controls.update { it.copy(facecamMirror = next) }
        masterCapture.setFacecamLook(controls.value.facecamRotation, next)
    }

    fun flipFacecamCamera() {
        val front = !controls.value.facecamFront
        controls.update { it.copy(facecamFront = front, facecamMirror = front) }
        viewModelScope.launch {
            masterCapture.setFacecamFront(front)
            masterCapture.setFacecamLook(controls.value.facecamRotation, front)
        }
    }

    /** Puts the TGK logo back (or shows it again) so it can be placed like any other layer. */
    fun addBrandLogo() {
        val existing = overlayService.layers.value.firstOrNull { it.id == "ov-logo" }
        if (existing != null) {
            overlayService.updateLayer("ov-logo") { it.copy(visible = true, locked = false) }
        } else {
            overlayService.addLayer(
                OverlayLayerModel(
                    id = "ov-logo",
                    title = "TGK Brand Logo",
                    mediaType = com.tgk.studio.domain.studio.OverlayMediaType.LOGO,
                    positionXPercent = 4f,
                    positionYPercent = 5f,
                    widthPercent = 8f,
                    heightPercent = 14.2f,
                ),
            )
        }
        selectOverlay("ov-logo")
    }

    /**
     * Puts the game screen into the edited canvas: [fill] = crop to cover the whole frame, otherwise show the whole
     * game inside the frame (a band in 9:16). The game is assumed 16:9.
     */
    fun fitScreenLayer(fill: Boolean) {
        val portrait = overlayService.editingCanvas.value == com.tgk.studio.domain.studio.OverlayCanvas.PORTRAIT
        val (w, h) = screenBox(frameAspect = if (portrait) 9f / 16f else 16f / 9f, fill = fill)
        overlayService.updateLayer(com.tgk.studio.domain.studio.SCREEN_LAYER_ID) { it.withScreenBox(w, h).copy(visible = true) }
    }

    /** Big centered game box for 9:16 Short Lives (fits cleanly between top and bottom TGK banners). */
    fun fitScreenShortBig() {
        overlayService.updateLayer(com.tgk.studio.domain.studio.SCREEN_LAYER_ID) {
            it.copy(
                widthPercent = 100f,
                heightPercent = 42f,
                scale = 1f,
                rotationDegrees = 0f,
                positionXPercent = 0f,
                positionYPercent = 29f,
                visible = true,
            )
        }
    }

    /** 1-tap 9:16 template: large centered game box with blurred background (room for TGK banners). */
    fun applyShortTemplateRetro() {
        overlayService.setEditingCanvas(com.tgk.studio.domain.studio.OverlayCanvas.PORTRAIT)
        fitScreenShortBig()
        setBlurBg(true)
    }

    /** 1-tap 9:16 template: entire uncropped game centered over soft blurred background. */
    fun applyShortTemplateCleanFit() {
        overlayService.setEditingCanvas(com.tgk.studio.domain.studio.OverlayCanvas.PORTRAIT)
        fitScreenLayer(fill = false)
        setBlurBg(true)
    }

    /** 1-tap 9:16 template: cropped full-screen 9:16 fill. */
    fun applyShortTemplateFullFill() {
        overlayService.setEditingCanvas(com.tgk.studio.domain.studio.OverlayCanvas.PORTRAIT)
        fitScreenLayer(fill = true)
    }

    private fun contentAspect(): Float = masterCapture.captureAspect.let { if (controls.value.gamePortrait) 1f / it else it }

    private fun screenBox(frameAspect: Float, fill: Boolean): Pair<Float, Float> {
        val contentAspect = contentAspect()
        val widthFull = (contentAspect >= frameAspect) != fill
        val w = if (widthFull) 100f else 100f * contentAspect / frameAspect
        val h = if (widthFull) 100f * frameAspect / contentAspect else 100f
        return w to h
    }

    private fun OverlayLayerModel.withScreenBox(w: Float, h: Float) = copy(
        widthPercent = w,
        heightPercent = h,
        scale = 1f,
        rotationDegrees = 0f,
        positionXPercent = (100f - w) / 2f,
        positionYPercent = (100f - h) / 2f,
    )

    /** Tells the app whether the game is portrait (phone upright) or landscape; resizes the capture and both game boxes. */
    fun setGameOrientation(portrait: Boolean, persist: Boolean = true) {
        if (controls.value.gamePortrait == portrait) return
        controls.update { it.copy(gamePortrait = portrait) }
        if (persist) gamePrefs.edit().putBoolean("game_portrait", portrait).apply()
        val running = uiState.value
        if (running.isMasterRunning) {
            // Live or "Preview before live": the running capture is resized (and the next frames are already upright).
            masterCapture.applyOrientationLive(portrait)
        } else {
            masterCapture.setMasterPortrait(portrait)
        }
        // Whole game visible in both outputs (the user can switch to Fill in Scene edit).
        val (lw, lh) = screenBox(16f / 9f, fill = false)
        val (pw, ph) = screenBox(9f / 16f, fill = false)
        overlayService.updateScreenLayers({ it.withScreenBox(lw, lh) }, { it.withScreenBox(pw, ph) })
    }

    fun moveOverlayOrder(id: String, delta: Int) {
        overlayService.moveLayerOrder(id, delta)
    }

    fun duplicateSelectedOverlay() {
        val src = overlayService.layers.value.firstOrNull { it.id == controls.value.selectedOverlayId } ?: return
        if (src.mediaType == com.tgk.studio.domain.studio.OverlayMediaType.SCREEN) return
        val copy = src.copy(
            id = "ov-${UUID.randomUUID().toString().substring(0, 6)}",
            title = "${src.title} copy".take(42),
            positionXPercent = (src.positionXPercent + 4f).coerceAtMost(95f),
            positionYPercent = (src.positionYPercent + 4f).coerceAtMost(95f),
        )
        overlayService.addLayer(copy)
        selectOverlay(copy.id)
    }

    /** delta > 0 brings the layer to the front (drawn later), delta < 0 sends it back. */
    fun moveSelectedOverlayOrder(delta: Int) {
        controls.value.selectedOverlayId?.let { overlayService.moveLayerOrder(it, delta) }
    }

    /** Adds a hosted URL "browser source" overlay. [source] must be an http(s) URL; size is % of the frame. */
    fun addWebOverlay(title: String, source: String, widthPercent: Float, heightPercent: Float) {
        val url = source.trim()
        if (!isValidOverlayUrl(url)) {
            controls.update { it.copy(statusNotice = TgkI18n.t("Enter a valid https:// or http:// overlay link.", "Sahi https:// ya http:// overlay link daalo.")) }
            return
        }
        val id = "ov-${UUID.randomUUID().toString().substring(0, 6)}"
        overlayService.addLayer(
            OverlayLayerModel(
                id = id,
                title = title.take(42).ifBlank { "Web overlay" },
                mediaType = com.tgk.studio.domain.studio.OverlayMediaType.WEB,
                webSource = url.take(MAX_WEB_SOURCE_CHARS),
                positionXPercent = if (widthPercent >= 99f) 0f else 4f,
                positionYPercent = 4f,
                widthPercent = widthPercent,
                heightPercent = heightPercent,
            ),
        )
        selectOverlay(id)
    }

    /**
     * Adds a ready-made look (LIVE badge, Playing badge, subscribe pill, lower third, ticker) on BOTH canvases,
     * each placed for its own frame. Move, resize or edit the text afterwards in Scene edit.
     */
    fun addOverlayTemplate(style: com.tgk.studio.domain.creator.AnimatedTextStyle) {
        data class Look(val title: String, val text: String, val sub: String, val aspect: Float, val l: List<Float>, val p: List<Float>)
        // l / p = x, y, width (all in % of the frame); the height follows from the pill's aspect ratio.
        val look = when (style) {
            com.tgk.studio.domain.creator.AnimatedTextStyle.LIVE_ANNOUNCEMENT ->
                Look("LIVE badge", "LIVE", "", 2.6f, listOf(89f, 2.5f, 9f), listOf(77f, 2f, 20f))
            com.tgk.studio.domain.creator.AnimatedTextStyle.STREAM_TITLE ->
                Look("Playing badge", controls.value.selectedGame?.label?.take(28) ?: "Mera game", "PLAYING", 4.5f, listOf(1.5f, 2.5f, 24f), listOf(3f, 2f, 58f))
            com.tgk.studio.domain.creator.AnimatedTextStyle.LOWER_THIRD ->
                Look("Lower third", "Mera naam", "TGK Gaming", 5.5f, listOf(3f, 82f, 34f), listOf(10f, 58f, 80f))
            com.tgk.studio.domain.creator.AnimatedTextStyle.SCROLLING_TICKER ->
                Look("Ticker", TgkI18n.t("Follow  •  Like  •  Share  •  TGK Gaming", "Follow karo  •  Like karo  •  Share karo  •  TGK Gaming"), "", 14f, listOf(20f, 91f, 60f), listOf(3f, 94f, 94f))
            else ->
                Look("Subscribe", TgkI18n.t("Subscribe!", "Subscribe karo!"), "", 4.5f, listOf(1.5f, 90f, 20f), listOf(25f, 9f, 50f))
        }
        val id = "ov-tpl-${UUID.randomUUID().toString().substring(0, 6)}"
        fun layer(pos: List<Float>, frameAspect: Float) = OverlayLayerModel(
            id = id,
            title = look.title,
            mediaType = com.tgk.studio.domain.studio.OverlayMediaType.TEXT,
            textContent = look.text,
            subtext = look.sub,
            textStyle = style,
            positionXPercent = pos[0],
            positionYPercent = pos[1],
            widthPercent = pos[2],
            heightPercent = pos[2] * frameAspect / look.aspect,
        )
        overlayService.upsertOnBothCanvases(layer(look.l, 16f / 9f), layer(look.p, 9f / 16f))
        selectOverlay(id)
    }

    fun addTextOverlay(text: String) {
        val clean = text.trim().ifBlank { "Mera text" }.take(42)
        val id = "ov-${UUID.randomUUID().toString().substring(0, 6)}"
        overlayService.addLayer(
            OverlayLayerModel(
                id = id,
                title = clean,
                mediaType = com.tgk.studio.domain.studio.OverlayMediaType.TEXT,
                textContent = clean,
                positionXPercent = 30f,
                positionYPercent = 40f,
            ),
        )
        selectOverlay(id)
    }

    /**
     * Imports a picked PNG/JPEG/GIF as an overlay. GIFs are kept as-is and animate in the stream; other images are
     * re-encoded as PNG. The box matches the picture's aspect on the canvas being edited (16:9 or 9:16); a picture with
     * the same shape as the canvas becomes a full-frame overlay.
     */
    fun addImageOverlay(uri: android.net.Uri) {
        val portrait = overlayService.editingCanvas.value == com.tgk.studio.domain.studio.OverlayCanvas.PORTRAIT
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val result = runCatching {
                val dir = java.io.File(appContext.filesDir, "overlays").apply { mkdirs() }
                val id = "ov-${UUID.randomUUID().toString().substring(0, 6)}"
                val head = ByteArray(6)
                val read = appContext.contentResolver.openInputStream(uri)?.use { it.read(head) } ?: -1
                val isGif = read == 6 && String(head, Charsets.US_ASCII).startsWith("GIF8")
                val file = java.io.File(dir, if (isGif) "$id.gif" else "$id.png")
                val imgW: Int
                val imgH: Int
                if (isGif) {
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { out ->
                            val copied = input.copyTo(out)
                            require(copied <= MAX_GIF_BYTES) { "gif too large" }
                        }
                    } ?: error("open failed")
                    val b = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(file.absolutePath, b)
                    imgW = b.outWidth
                    imgH = b.outHeight
                } else {
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    appContext.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "invalid image" }
                    var sample = 1
                    while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) sample *= 2
                    val bmp = appContext.contentResolver.openInputStream(uri)?.use {
                        android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                    } ?: error("decode failed")
                    file.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    imgW = bmp.width
                    imgH = bmp.height
                    bmp.recycle()
                }
                require(imgW > 0 && imgH > 0) { "invalid image" }
                val imgAspect = imgW.toFloat() / imgH.toFloat()
                val frameAspect = if (portrait) 9f / 16f else 16f / 9f
                var x = 0f
                var y = 0f
                var w = 100f
                var h = 100f
                if (kotlin.math.abs(imgAspect / frameAspect - 1f) >= 0.2f) {
                    h = 40f
                    w = h * imgAspect / frameAspect
                    if (w > 90f) { val k = 90f / w; w *= k; h *= k }
                    x = (100f - w) / 2f
                    y = (100f - h) / 2f
                }
                OverlayLayerModel(
                    id = id,
                    title = if (isGif) "GIF" else "Image",
                    mediaType = if (isGif) com.tgk.studio.domain.studio.OverlayMediaType.ANIMATED_GIF
                    else com.tgk.studio.domain.studio.OverlayMediaType.IMAGE_PNG,
                    assetUri = file.absolutePath,
                    positionXPercent = x,
                    positionYPercent = y,
                    widthPercent = w,
                    heightPercent = h,
                )
            }
            result.onSuccess { layer ->
                overlayService.addLayer(layer)
                selectOverlay(layer.id)
            }.onFailure {
                controls.update { c -> c.copy(statusNotice = TgkI18n.t("Could not add the image/GIF (a GIF must be under 25 MB). Try another file.", "Image/GIF add nahi ho paayi (GIF 25 MB se chhoti honi chahiye). Dusri file try karo.")) }
            }
        }
    }

    fun dismissNotice() {
        controls.update { it.copy(statusNotice = null) }
    }
}

private const val GAME_OVERLAY_ID = "ov-game"
private const val FACECAM_ID = "ov-facecam"
private const val CHAT_ID = "ov-chat"

private const val SNAP_PERCENT = 1.5f
private const val MAX_GIF_BYTES = 25L * 1024 * 1024
