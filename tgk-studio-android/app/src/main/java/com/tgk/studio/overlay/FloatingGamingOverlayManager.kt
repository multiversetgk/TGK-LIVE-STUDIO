package com.tgk.studio.overlay

import com.tgk.studio.core.i18n.TgkI18n
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.composed
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.tgk.studio.MainActivity
import com.tgk.studio.domain.gaming.FloatingPanelTab
import com.tgk.studio.domain.gaming.GamingScreencastController
import com.tgk.studio.domain.gaming.GamingScreencastState
import com.tgk.studio.domain.gaming.ScreencastFrameOutputMode
import com.tgk.studio.domain.gaming.StreamHealthGrade
import com.tgk.studio.domain.studio.StudioSceneService
import com.tgk.studio.feature.settings.overlay.OverlayPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Native Android SYSTEM_ALERT_WINDOW movable floating control panel for Gaming Screencast.
 *
 * Lifecycle & Compliance:
 * - Strictly checks Settings.canDrawOverlays(context) before adding a TYPE_APPLICATION_OVERLAY window.
 * - Hosts Jetpack Compose inside a dedicated LifecycleOwner + SavedStateRegistryOwner attached to
 *   BroadcastForegroundService so it survives app switching while gaming.
 * - Supports drag positioning with screen-edge snapping and safe teardown on service destroy or
 *   permission revocation.
 */
@Singleton
class FloatingGamingOverlayManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val screencastController: GamingScreencastController,
    private val sceneService: StudioSceneService,
    private val overlaySettings: OverlaySettingsStore,
    private val overlayService: com.tgk.studio.domain.studio.StudioOverlayService,
    private val multiOutputEngine: com.tgk.studio.domain.multioutput.MultiOutputEngine,
    private val masterCapture: com.tgk.studio.domain.multioutput.MasterCaptureController,
    private val audioMixerEngine: com.tgk.studio.domain.audio.AudioMixerEngine,
    private val markerRecorder: com.tgk.studio.feature.livestudio.MarkerRecorder,
    private val accountLive: com.tgk.studio.feature.livestudio.AccountLiveController,
    private val interaction: com.tgk.studio.domain.interaction.VtuberAndInteractionManager,
    private val sceneCompositor: com.tgk.studio.core.media.gl.MultiTargetGlEsSceneCompositor,
    private val previewController: com.tgk.studio.domain.multioutput.ScenePreviewController,
) {
    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate,
    )
    private var privacyAutoOffJob: kotlinx.coroutines.Job? = null

    private val windowManager: WindowManager by lazy {
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    private var overlayView: ComposeView? = null
    private var chatView: ComposeView? = null
    private var chatParams: WindowManager.LayoutParams? = null
    private val chatEditing = kotlinx.coroutines.flow.MutableStateFlow(false)
    private var previewView: ComposeView? = null
    private var previewParams: WindowManager.LayoutParams? = null
    private val previewOpen = kotlinx.coroutines.flow.MutableStateFlow(false)
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null

    val isAttached: Boolean
        get() = overlayView != null

    fun attachIfPermitted(): Boolean {
        if (overlayView != null) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            screencastController.updatePermissions(hasOverlayPermission = false)
            return false
        }

        val metrics = context.resources.displayMetrics
        val panelState = screencastController.state.value.floatingPanel
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (panelState.normalizedX * metrics.widthPixels).roundToInt().coerceAtLeast(12)
            y = (panelState.normalizedY * metrics.heightPixels).roundToInt().coerceAtLeast(96)
        }

        val owner = OverlayLifecycleOwner().apply { onCreate() }
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val legacyState by screencastController.state.collectAsState()
                // Record and the audio controls drive the real engine; mirror its real state in the panel.
                val multi by multiOutputEngine.snapshot.collectAsState()
                val audio by audioMixerEngine.state.collectAsState()
                val micBus = audio.inputBuses.firstOrNull { it.busId == com.tgk.studio.domain.audio.AudioStudioState.BUS_MICROPHONE }
                val gameBus = audio.inputBuses.firstOrNull { it.busId == com.tgk.studio.domain.audio.AudioStudioState.BUS_INTERNAL_AUDIO }
                // Real numbers from the running engine (the legacy screencast telemetry is never fed, so it showed 0).
                var fps by remember { mutableStateOf(0) }
                var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) {
                    var lastN = sceneCompositor.compositedFrameCount
                    var lastT = android.os.SystemClock.elapsedRealtime()
                    while (true) {
                        delay(1_000)
                        val n = sceneCompositor.compositedFrameCount
                        val t = android.os.SystemClock.elapsedRealtime()
                        fps = ((n - lastN) * 1000f / (t - lastT).coerceAtLeast(1L)).roundToInt()
                        lastN = n
                        lastT = t
                        nowMs = System.currentTimeMillis()
                    }
                }
                val liveSince = multi.statuses.values
                    .filterIsInstance<com.tgk.studio.domain.multioutput.OutputConnectionStatus.Live>()
                    .minOfOrNull { it.startedAtEpochMs }
                val telem = multi.telemetry.values
                val dropPct = telem.maxOfOrNull { it.dropRatePercent } ?: 0.0
                val health = when {
                    liveSince == null -> StreamHealthGrade.STANDBY
                    dropPct < 1.0 -> StreamHealthGrade.EXCELLENT
                    dropPct < 3.0 -> StreamHealthGrade.GOOD
                    dropPct < 8.0 -> StreamHealthGrade.DEGRADED
                    else -> StreamHealthGrade.CRITICAL
                }
                val chatState by interaction.state.collectAsState()
                val liveUi by accountLive.state.collectAsState()
                var voicePreset by remember { mutableStateOf(masterCapture.voicePresetName) }
                var audioDucking by remember { mutableStateOf(masterCapture.audioDuckingEnabled) }
                val viewerMap by accountLive.viewers.collectAsState()
                val state = legacyState.copy(
                    telemetry = legacyState.telemetry.copy(
                        gameplayFps = fps.toFloat(),
                        streamFps = fps.toFloat(),
                        bitrateKbps = (telem.sumOf { it.currentBandwidthBps } / 1000L).toInt(),
                        droppedFrames = telem.sumOf { it.droppedFrames },
                        streamHealth = health,
                    ),
                    isRecording = false,
                    audioMix = legacyState.audioMix.copy(
                        micMuted = micBus?.isMuted ?: false,
                        micVolume = (micBus?.volumePercent ?: 100) / 100f,
                        internalAudioMuted = gameBus?.isMuted ?: false,
                        internalAudioVolume = (gameBus?.volumePercent ?: 100) / 100f,
                    ),
                )
                val chatEditingNow by chatEditing.collectAsState()
                val previewOpenNow by previewOpen.collectAsState()
                val sceneState by sceneService.state.collectAsState()
                val prefs by overlaySettings.prefs.collectAsState()
                val overlayLayers by overlayService.layers.collectAsState()
                FloatingGamingOverlayContent(
                    state = state,
                    prefs = prefs,
                    overlayLayers = overlayLayers,
                    onOverlayUpdate = { id, t -> overlayService.updateLayer(id, t) },
                    onOverlayAddText = { text ->
                        overlayService.addLayer(
                            com.tgk.studio.domain.studio.OverlayLayerModel(
                                id = "ov-" + java.util.UUID.randomUUID().toString().substring(0, 6),
                                title = text,
                                mediaType = com.tgk.studio.domain.studio.OverlayMediaType.TEXT,
                                textContent = text,
                                positionXPercent = 30f,
                                positionYPercent = 45f,
                            ),
                        )
                    },
                    liveSinceMs = liveSince,
                    nowMs = nowMs,
                    viewerCount = if (viewerMap.isEmpty()) null else viewerMap.values.sum(),
                    chatLines = chatState.chatMessages.filter { !it.isRemovedByModeration }.takeLast(10)
                        .map { "[${it.sourceBadgeLabel()}] ${it.authorName}" to it.text },
                    chatStatus = liveUi.chatStatus,
                    chatMode = liveUi.chatMode,
                    chatNote = liveUi.chatNote,
                    voicePreset = voicePreset,
                    onVoicePreset = { name -> voicePreset = name; masterCapture.setVoicePreset(name) },
                    audioDucking = audioDucking,
                    onToggleAudioDucking = {
                        audioDucking = !audioDucking
                        masterCapture.setAudioDuckingEnabled(audioDucking)
                    },
                    chatEditing = chatEditingNow,
                    onToggleChatEdit = { setChatEditing(!chatEditingNow) },
                    onStopLive = { scope.launch { accountLive.finish() } },
                    sceneOptions = sceneState.scenes.map { it.id to it.name },
                    onDragDelta = { dx, dy -> moveOverlayBy(dx, dy) },
                    onDragEnd = { snapOverlayToHorizontalEdge() },
                    onToggleExpanded = {
                        screencastController.setFloatingPanelExpanded(!state.floatingPanel.expanded)
                    },
                    onSelectTab = { tab -> screencastController.selectFloatingPanelTab(tab) },
                    markerCount = markerRecorder.markers.collectAsState().value.size,
                    onAddMarker = {
                        if (liveSince != null) markerRecorder.add()
                    },
                    onToggleMicMute = {
                        val muted = !state.audioMix.micMuted
                        audioMixerEngine.setBusMuted(com.tgk.studio.domain.audio.AudioStudioState.BUS_MICROPHONE, muted)
                        masterCapture.setMicMuted(muted)
                    },
                    onMicVolumeChange = {
                        val percent = (it * 100f).roundToInt().coerceIn(0, 150)
                        audioMixerEngine.setBusVolume(com.tgk.studio.domain.audio.AudioStudioState.BUS_MICROPHONE, percent)
                        masterCapture.setMicVolumePercent(percent)
                    },
                    onInternalAudioMuteToggle = {
                        val muted = !state.audioMix.internalAudioMuted
                        audioMixerEngine.setBusMuted(com.tgk.studio.domain.audio.AudioStudioState.BUS_INTERNAL_AUDIO, muted)
                        masterCapture.setGameMuted(muted)
                    },
                    onInternalAudioVolumeChange = {
                        val percent = (it * 100f).roundToInt().coerceIn(0, 150)
                        audioMixerEngine.setBusVolume(com.tgk.studio.domain.audio.AudioStudioState.BUS_INTERNAL_AUDIO, percent)
                        masterCapture.setGameVolumePercent(percent)
                    },
                    onTogglePrivacyScreen = {
                        screencastController.setPrivacyScreenEnabled(!state.privacyScreen.enabled)
                    },
                    onSelectScene = { id, name ->
                        sceneService.switchActiveScene(id)
                        screencastController.switchScene(id, name)
                    },
                    onReturnToStudio = { returnToTgkStudio() },
                    previewOn = previewOpenNow,
                    onTogglePreview = { togglePreviewWindow() },
                )
            }
        }

        return runCatching {
            windowManager.addView(view, params)
            overlayView = view
            layoutParams = params
            lifecycleOwner = owner
            owner.onResume()
            startPrivacyAutoOffWatcher()
            attachChatOverlay()
            true
        }.getOrElse {
            owner.onDestroy()
            false
        }
    }

    /** Prism-style screensaver timer: the privacy screen switches itself off after the chosen delay. */
    private fun startPrivacyAutoOffWatcher() {
        privacyAutoOffJob?.cancel()
        privacyAutoOffJob = scope.launch {
            kotlinx.coroutines.flow.combine(
                screencastController.state.map { it.privacyScreen.enabled }.distinctUntilChanged(),
                overlaySettings.prefs.map { it.privacyAutoOffSec }.distinctUntilChanged(),
            ) { enabled, sec -> enabled to sec }.collectLatest { (enabled, sec) ->
                if (enabled && sec > 0) {
                    delay(sec * 1_000L)
                    screencastController.setPrivacyScreenEnabled(false)
                }
            }
        }
    }

    /** Transparent, touch-through viewers' chat over the game (Prism's comment overlay). Streamer-only in single-app capture. */
    private fun attachChatOverlay() {
        if (chatView != null) return
        val owner = lifecycleOwner ?: return
        val metrics = context.resources.displayMetrics
        val saved = com.tgk.studio.core.ui.settings.TgkSettings.chatBox(context)
        val defaultW = (metrics.widthPixels * 0.40f).roundToInt()
        val defaultH = (metrics.heightPixels * 0.22f).roundToInt()
        val params = WindowManager.LayoutParams(
            (saved?.get(2) ?: defaultW).coerceIn(CHAT_MIN_W_PX, metrics.widthPixels),
            (saved?.get(3) ?: defaultH).coerceIn(CHAT_MIN_H_PX, metrics.heightPixels),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (saved?.get(0) ?: 12).coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
            y = (saved?.get(1) ?: (metrics.heightPixels * 0.45f).roundToInt()).coerceIn(0, (metrics.heightPixels - height).coerceAtLeast(0))
        }
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val editing by chatEditing.collectAsState()
                GameChatOverlay(
                    interaction = interaction,
                    appContext = context,
                    editing = editing,
                    onMove = { dx, dy -> moveChatBy(dx, dy) },
                    onResize = { dw, dh -> resizeChatBy(dw, dh) },
                    onGestureEnd = { saveChatBox() },
                    onDone = { setChatEditing(false) },
                )
            }
        }
        runCatching {
            windowManager.addView(view, params)
            chatView = view
            chatParams = params
        }
    }

    /** Small see-what-viewers-get window (the eye in the panel header). Drag to move, X to close. */
    private fun togglePreviewWindow() {
        if (previewView != null) { closePreviewWindow(); return }
        val owner = lifecycleOwner ?: return
        val m = context.resources.displayMetrics
        // Match the user's chosen output shape EVEN during pre-live preview (accountLive.portraitOnly only flips after Go Live).
        val prefsPortraitOnly = context.getSharedPreferences("tgk_live_prefs", Context.MODE_PRIVATE)
            .getBoolean("lf_portrait_only", false)
        val tall = accountLive.portraitOnly.value || prefsPortraitOnly
        // Always base preview size on the shorter screen side so opening the Eye while in landscape never overflows.
        val shortSide = minOf(m.widthPixels, m.heightPixels)
        val w = (shortSide * if (tall) 0.34f else 0.46f).roundToInt()
        val h = (if (tall) w * 16f / 9f else w * 9f / 16f).roundToInt()
        val params = WindowManager.LayoutParams(
            w,
            h,
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (m.widthPixels * 0.04f).roundToInt()
            y = (m.heightPixels * 0.12f).roundToInt()
        }
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .border(2.dp, Color(0xFFE2FF00), RoundedCornerShape(12.dp)),
                ) {
                    com.tgk.studio.feature.livestudio.ScenePreviewSurface(
                        previewId = "floating-eye",
                        controller = previewController,
                        sceneRunning = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Drag area (the whole window) sits above the picture; X closes.
                    Box(Modifier.fillMaxSize().rawDrag({ dx, dy -> movePreviewBy(dx, dy) }, {}))
                    // Honest diagnostic hint only when capture frames aren't visibly showing yet.
                    val diag = com.tgk.studio.core.media.capture.CaptureDiagnostics
                    var statusHint by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(Unit) {
                        var last = diag.sourceFrames.get()
                        while (true) {
                            delay(1_000)
                            val n = diag.sourceFrames.get()
                            val fps = n - last
                            last = n
                            statusHint = when {
                                diag.screenHidden -> TgkI18n.t("Screen layer OFF in Scene edit", "Scene edit me Screen layer band hai")
                                diag.lastGlError != 0 -> "GL error 0x${diag.lastGlError.toString(16)}"
                                diag.contentVisible == false -> TgkI18n.t("App hidden / blocked by Android", "Android ne app hide/block kiya")
                                fps == 0L && !diag.hasRealFrame -> TgkI18n.t("Waiting for game frames…", "Game frames ka wait…")
                                else -> null
                            }
                        }
                    }
                    statusHint?.let { msg ->
                        Text(
                            msg,
                            color = Color(0xFFE2FF00),
                            fontSize = 10.sp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xCC000000))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(0xAA000000))
                            .clickable { closePreviewWindow() },
                        contentAlignment = Alignment.Center,
                    ) { Text("×", color = Color.White, fontSize = 16.sp) }
                    var previewDim by remember { mutableStateOf(false) }
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (previewDim) Color(0xCCE2FF00) else Color(0xAA000000))
                            .clickable {
                                previewDim = !previewDim
                                setPreviewAlpha(if (previewDim) 0.55f else 1f)
                            }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (previewDim) "55%" else "100%",
                            color = if (previewDim) Color.Black else Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    // Aspect-locked corner resize handle.
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(32.dp)
                            .rawDrag({ dx, dy -> resizePreviewBy(dx, dy, tall) }, {}),
                        contentAlignment = Alignment.BottomEnd,
                    ) {
                        Box(
                            Modifier
                                .padding(4.dp)
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE2FF00))
                                .border(1.5.dp, Color.Black, CircleShape),
                        )
                    }
                }
            }
        }
        runCatching {
            windowManager.addView(view, params)
            previewView = view
            previewParams = params
            previewOpen.value = true
        }
    }

    private fun movePreviewBy(dx: Float, dy: Float) {
        val view = previewView ?: return
        val p = previewParams ?: return
        val m = context.resources.displayMetrics
        p.x = (p.x + dx.roundToInt()).coerceIn(0, (m.widthPixels - p.width).coerceAtLeast(0))
        p.y = (p.y + dy.roundToInt()).coerceIn(0, (m.heightPixels - p.height).coerceAtLeast(0))
        runCatching { windowManager.updateViewLayout(view, p) }
    }

    private fun resizePreviewBy(dx: Float, dy: Float, tall: Boolean) {
        val view = previewView ?: return
        val p = previewParams ?: return
        val m = context.resources.displayMetrics
        val shortSide = minOf(m.widthPixels, m.heightPixels)
        val minW = (shortSide * 0.24f).roundToInt().coerceAtLeast(120)
        val maxW = (shortSide * 0.62f).roundToInt().coerceAtLeast(minW)
        val delta = (dx + dy * if (tall) 0.56f else 1.1f) * 0.6f
        val newW = (p.width + delta.roundToInt()).coerceIn(minW, maxW)
        val newH = (if (tall) newW * 16f / 9f else newW * 9f / 16f).roundToInt()
        if (newW == p.width && newH == p.height) return
        p.width = newW
        p.height = newH
        p.x = p.x.coerceIn(0, (m.widthPixels - p.width).coerceAtLeast(0))
        p.y = p.y.coerceIn(0, (m.heightPixels - p.height).coerceAtLeast(0))
        runCatching { windowManager.updateViewLayout(view, p) }
    }

    private fun setPreviewAlpha(alpha: Float) {
        val view = previewView ?: return
        val p = previewParams ?: return
        p.alpha = alpha.coerceIn(0.25f, 1f)
        runCatching { windowManager.updateViewLayout(view, p) }
    }

    private fun closePreviewWindow() {
        previewOpen.value = false
        previewParams = null
        val view = previewView ?: return
        previewView = null
        runCatching { windowManager.removeViewImmediate(view) }
    }

    /** Edit mode lets the streamer drag the chat and pull its corner; otherwise touches pass through to the game. */
    private fun setChatEditing(on: Boolean) {
        chatEditing.value = on
        val view = chatView ?: return
        val p = chatParams ?: return
        p.flags = if (on) {
            p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        runCatching { windowManager.updateViewLayout(view, p) }
    }

    private fun moveChatBy(dx: Float, dy: Float) {
        val view = chatView ?: return
        val p = chatParams ?: return
        val m = context.resources.displayMetrics
        p.x = (p.x + dx.roundToInt()).coerceIn(0, (m.widthPixels - p.width).coerceAtLeast(0))
        p.y = (p.y + dy.roundToInt()).coerceIn(0, (m.heightPixels - p.height).coerceAtLeast(0))
        runCatching { windowManager.updateViewLayout(view, p) }
    }

    private fun resizeChatBy(dw: Float, dh: Float) {
        val view = chatView ?: return
        val p = chatParams ?: return
        val m = context.resources.displayMetrics
        p.width = (p.width + dw.roundToInt()).coerceIn(CHAT_MIN_W_PX, (m.widthPixels - p.x).coerceAtLeast(CHAT_MIN_W_PX))
        p.height = (p.height + dh.roundToInt()).coerceIn(CHAT_MIN_H_PX, (m.heightPixels - p.y).coerceAtLeast(CHAT_MIN_H_PX))
        runCatching { windowManager.updateViewLayout(view, p) }
    }

    private fun saveChatBox() {
        val p = chatParams ?: return
        com.tgk.studio.core.ui.settings.TgkSettings.setChatBox(context, p.x, p.y, p.width, p.height)
    }

    private fun detachChatOverlay() {
        chatEditing.value = false
        chatParams = null
        val view = chatView ?: return
        chatView = null
        runCatching { windowManager.removeViewImmediate(view) }
    }

    fun detach() {
        closePreviewWindow()
        detachChatOverlay()
        privacyAutoOffJob?.cancel()
        privacyAutoOffJob = null
        val view = overlayView ?: return
        overlayView = null
        layoutParams = null
        runCatching { windowManager.removeViewImmediate(view) }
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
    }

    private fun moveOverlayBy(dx: Float, dy: Float) {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val metrics = context.resources.displayMetrics
        params.x = (params.x + dx.roundToInt()).coerceIn(0, (metrics.widthPixels - 120).coerceAtLeast(0))
        params.y = (params.y + dy.roundToInt()).coerceIn(64, (metrics.heightPixels - 160).coerceAtLeast(64))
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun snapOverlayToHorizontalEdge() {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val metrics = context.resources.displayMetrics
        val normalizedX = if (metrics.widthPixels > 0) params.x.toFloat() / metrics.widthPixels else 0.96f
        val normalizedY = if (metrics.heightPixels > 0) params.y.toFloat() / metrics.heightPixels else 0.32f
        screencastController.updateFloatingPanelPosition(
            normalizedX = normalizedX,
            normalizedY = normalizedY,
            snapToEdge = true,
        )
        val snapped = screencastController.state.value.floatingPanel
        params.x = if (snapped.normalizedX < 0.5f) 16 else (metrics.widthPixels - view.width - 16).coerceAtLeast(16)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun returnToTgkStudio() {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        context.startActivity(intent)
    }

    private class OverlayLifecycleOwner :
        LifecycleOwner,
        ViewModelStoreOwner,
        SavedStateRegistryOwner {

        private val lifecycleRegistry = LifecycleRegistry(this)
        private val store = ViewModelStore()
        private val savedStateController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val viewModelStore: ViewModelStore
            get() = store

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        fun onCreate() {
            savedStateController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }

        fun onResume() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun onDestroy() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            store.clear()
        }
    }
}

@Composable
private fun FloatingGamingOverlayContent(
    state: GamingScreencastState,
    prefs: OverlayPrefs,
    overlayLayers: List<com.tgk.studio.domain.studio.OverlayLayerModel>,
    onOverlayUpdate: (String, (com.tgk.studio.domain.studio.OverlayLayerModel) -> com.tgk.studio.domain.studio.OverlayLayerModel) -> Unit,
    onOverlayAddText: (String) -> Unit,
    liveSinceMs: Long?,
    nowMs: Long,
    viewerCount: Long?,
    chatLines: List<Pair<String, String>>,
    chatStatus: String?,
    chatMode: String?,
    chatNote: String? = null,
    voicePreset: String,
    onVoicePreset: (String) -> Unit,
    audioDucking: Boolean,
    onToggleAudioDucking: () -> Unit,
    chatEditing: Boolean,
    onToggleChatEdit: () -> Unit,
    onStopLive: () -> Unit,
    sceneOptions: List<Pair<String, String>>,
    onDragDelta: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onToggleExpanded: () -> Unit,
    onSelectTab: (FloatingPanelTab) -> Unit,
    markerCount: Int,
    onAddMarker: () -> Unit,
    onToggleMicMute: () -> Unit,
    onMicVolumeChange: (Float) -> Unit,
    onInternalAudioMuteToggle: () -> Unit,
    onInternalAudioVolumeChange: (Float) -> Unit,
    onTogglePrivacyScreen: () -> Unit,
    onSelectScene: (String, String) -> Unit,
    onReturnToStudio: () -> Unit,
    previewOn: Boolean,
    onTogglePreview: () -> Unit,
) {
    val bgDark = Color(0xFF11151E).copy(alpha = prefs.opacityPercent / 100f)
    val hiddenTabs = prefs.hiddenTabs.map { FloatingPanelTab.valueOf(it.name) }.toSet()
    val activeTab = state.floatingPanel.activeTab.takeUnless { it in hiddenTabs } ?: FloatingPanelTab.CONTROLS
    val borderStroke = if (state.frameOutputMode == ScreencastFrameOutputMode.PRIVACY_SCENE) {
        Color(0xFF8B5CF6)
    } else {
        Color(0x33FFFFFF)
    }

    val dragModifier = Modifier.pointerInput(Unit) {
        detectDragGestures(
            onDragEnd = { onDragEnd() },
            onDrag = { change, dragAmount ->
                change.consume()
                onDragDelta(dragAmount.x, dragAmount.y)
            },
        )
    }

    if (!state.floatingPanel.expanded) {
        Row(
            modifier = dragModifier
                .clip(RoundedCornerShape(24.dp))
                .background(bgDark)
                .border(1.5.dp, borderStroke, RoundedCornerShape(24.dp))
                .clickable { onToggleExpanded() }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            state.privacyScreen.enabled -> Color(0xFF8B5CF6)
                            liveSinceMs != null -> Color(0xFFEF4444)
                            else -> Color(0xFF00E5FF)
                        },
                    ),
            )
            Text(
                text = when {
                    state.privacyScreen.enabled -> "PRIVACY"
                    liveSinceMs != null -> "LIVE"
                    else -> "TGK"
                },
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            if (liveSinceMs != null) {
                Text(
                    text = formatElapsed(nowMs - liveSinceMs),
                    color = Color(0xFFCBD5E1),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (viewerCount != null) {
                    Text(
                        text = "\uD83D\uDC41 $viewerCount",
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = dragModifier
            .width(prefs.size.widthDp.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(bgDark)
            .border(1.dp, borderStroke, RoundedCornerShape(20.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Prism-style header: red dot + timer, kbps, minimize
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (liveSinceMs != null) Color(0xFFEF4444) else Color(0xFF64748B)),
            )
            Text(
                text = formatElapsed(if (liveSinceMs != null) nowMs - liveSinceMs else 0L),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "\uD83D\uDC64 ${viewerCount?.toString() ?: "—"}",
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp,
            )
            Text(
                text = "${state.telemetry.bitrateKbps} kbps",
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp,
            )
            Spacer(modifier = Modifier.weight(1f))
            androidx.compose.material3.Icon(
                imageVector = if (previewOn) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                contentDescription = "Preview",
                tint = if (previewOn) Color(0xFFE2FF00) else Color.White,
                modifier = Modifier.size(22.dp).clickable(onClick = onTogglePreview),
            )
            Text(
                text = "−",
                color = Color.White,
                fontSize = 20.sp,
                modifier = Modifier.clickable { onToggleExpanded() }.padding(horizontal = 8.dp),
            )
        }

        when (activeTab) {
            FloatingPanelTab.CONTROLS -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onToggleMicMute,
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isMicEffectivelyMuted) Color(0xFFF59E0B) else Color(0xFF1F2737),
                        ),
                    ) {
                        Text(if (state.isMicEffectivelyMuted) "Mic band" else TgkI18n.t("Mic on", "Mic chalu"), fontSize = 11.sp, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = onAddMarker,
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2737)),
                    ) {
                        Text(if (markerCount == 0) "Marker" else "Marker ($markerCount)", fontSize = 11.sp, maxLines = 1, softWrap = false)
                    }
                }
                Button(
                    onClick = onTogglePrivacyScreen,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.privacyScreen.enabled) Color(0xFF8B5CF6) else Color(0xFF287BFF),
                    ),
                ) {
                    Text(
                        text = if (state.privacyScreen.enabled) {
                            TgkI18n.t("Remove screen saver", "Screen saver hatao")
                        } else {
                            TgkI18n.t("Show screen saver (privacy)", "Screen saver lagao (privacy)")
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (liveSinceMs != null) {
                    var confirmStop by remember { mutableStateOf(false) }
                    Button(
                        onClick = { if (confirmStop) onStopLive() else confirmStop = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    ) {
                        Text(
                            text = if (confirmStop) TgkI18n.t("Sure? End live", "Pakka? Live band karo") else TgkI18n.t("End live", "Live band karo"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            FloatingPanelTab.AUDIO -> {
                Text(
                    text = "Mic Volume (${GamingScreencastController.formatVolumePercent(state.audioMix.micVolume)}%)",
                    color = Color.White,
                    fontSize = 11.sp,
                )
                Slider(
                    value = state.audioMix.micVolume,
                    onValueChange = onMicVolumeChange,
                    valueRange = 0f..1.5f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFFE2FF00)),
                )
                Text(text = "Voice", color = Color.White, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("OFF" to "Off", "CLEAR" to "Clear", "STUDIO" to "Studio", "LOUD" to "Loud").forEach { (key, label) ->
                        Button(
                            onClick = { onVoicePreset(key) },
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (voicePreset == key) Color(0xFFE2FF00) else Color(0xFF1F2737),
                                contentColor = if (voicePreset == key) Color.Black else Color.White,
                            ),
                        ) { Text(label, fontSize = 11.sp, maxLines = 1, softWrap = false) }
                    }
                }
                Text(
                    text = "Game Audio (${GamingScreencastController.formatVolumePercent(state.audioMix.internalAudioVolume)}%)",
                    color = Color.White,
                    fontSize = 11.sp,
                )
                Slider(
                    value = state.audioMix.internalAudioVolume,
                    onValueChange = onInternalAudioVolumeChange,
                    valueRange = 0f..1.5f,
                    enabled = state.compliance.internalAudioCaptureSupported &&
                        state.audioMix.internalAudioPolicyPermitted,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF8B5CF6)),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = onToggleMicMute, modifier = Modifier.weight(1f)) {
                        Text(if (state.audioMix.micMuted) "Unmute Mic" else "Mute Mic", fontSize = 10.sp)
                    }
                    Button(onClick = onInternalAudioMuteToggle, modifier = Modifier.weight(1f)) {
                        Text(
                            if (state.audioMix.internalAudioMuted) "Unmute Game" else "Mute Game",
                            fontSize = 10.sp,
                        )
                    }
                }
                Button(
                    onClick = onToggleAudioDucking,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (audioDucking) Color(0xFFE2FF00) else Color(0xFF1F2737),
                        contentColor = if (audioDucking) Color.Black else Color.White,
                    ),
                ) {
                    Text(
                        if (audioDucking) TgkI18n.t("Auto-duck -8dB: ON", "Auto-duck -8dB: ON") else TgkI18n.t("Auto-duck -8dB: OFF", "Auto-duck -8dB: OFF"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            FloatingPanelTab.SCENES -> {
                sceneOptions.take(4).forEach { (id, name) ->
                    val isCurrent = state.activeSceneId == id
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isCurrent) Color(0xFF287BFF) else Color(0xFF181D28))
                            .clickable { onSelectScene(id, name) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = if (isCurrent) "ACTIVE · $name" else name,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            FloatingPanelTab.CHAT -> {
                Text(
                    text = "Viewers ki chat" + when (chatMode) {
                        "fast" -> " · fast"
                        "slow" -> " · slow" + (chatNote?.let { " ($it)" } ?: "")
                        else -> ""
                    },
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (chatLines.isEmpty()) {
                    Text(
                        text = chatStatus ?: if (liveSinceMs != null) TgkI18n.t("No messages yet.", "Abhi koi message nahi.") else "Live hone ke baad chat yahan aayegi.",
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp,
                    )
                } else {
                    chatLines.forEach { (author, text) ->
                        Text(
                            text = "$author: $text",
                            color = Color.White,
                            fontSize = 10.sp,
                            maxLines = 2,
                        )
                    }
                }
                // Chat shown over the game (only you see it): how see-through it is, and where / how big.
                val ctx = androidx.compose.ui.platform.LocalContext.current
                var chatOpacity by remember { mutableStateOf(com.tgk.studio.core.ui.settings.TgkSettings.chatOpacity(ctx)) }
                Text(
                    text = TgkI18n.t("Chat see-through (${(chatOpacity * 100).roundToInt()}% solid)", "Chat transparency (${(chatOpacity * 100).roundToInt()}% gaadha)"),
                    color = Color.White,
                    fontSize = 11.sp,
                )
                Slider(
                    value = chatOpacity,
                    onValueChange = {
                        chatOpacity = it
                        com.tgk.studio.core.ui.settings.TgkSettings.setChatOpacity(ctx, it)
                    },
                    valueRange = 0.1f..1f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFFE2FF00)),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (chatEditing) Color(0xFFE2FF00) else Color(0xFF2A2F3B))
                        .clickable(onClick = onToggleChatEdit)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = if (chatEditing) TgkI18n.t("Done adjusting", "Adjust ho gaya") else TgkI18n.t("Move / resize chat", "Chat hilao / bada-chhota karo"),
                        color = if (chatEditing) Color.Black else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            FloatingPanelTab.OVERLAYS -> {
                Text(
                    text = TgkI18n.t("Overlays (shown in the stream)", "Overlay (stream me dikhte hain)"),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                overlayLayers.take(4).forEach { layer ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (layer.visible) Color(0xFF10B981) else Color(0xFF475569))
                                    .clickable { onOverlayUpdate(layer.id) { it.copy(visible = !it.visible) } }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(if (layer.visible) "ON" else "OFF", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = layer.title.take(18),
                                color = Color.White,
                                fontSize = 10.sp,
                                maxLines = 1,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(
                                "◀" to { l: com.tgk.studio.domain.studio.OverlayLayerModel -> l.copy(positionXPercent = l.positionXPercent - 5f) },
                                "▶" to { l: com.tgk.studio.domain.studio.OverlayLayerModel -> l.copy(positionXPercent = l.positionXPercent + 5f) },
                                "▲" to { l: com.tgk.studio.domain.studio.OverlayLayerModel -> l.copy(positionYPercent = l.positionYPercent - 5f) },
                                "▼" to { l: com.tgk.studio.domain.studio.OverlayLayerModel -> l.copy(positionYPercent = l.positionYPercent + 5f) },
                                "−" to { l: com.tgk.studio.domain.studio.OverlayLayerModel -> l.copy(scale = l.scale - 0.15f) },
                                "+" to { l: com.tgk.studio.domain.studio.OverlayLayerModel -> l.copy(scale = l.scale + 0.15f) },
                            ).forEach { (label, change) ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF181D28))
                                        .clickable { onOverlayUpdate(layer.id, change) }
                                        .padding(vertical = 5.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(label, color = Color(0xFF00E5FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("LIVE", "Subscribe", "BRB").forEach { t ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF287BFF))
                                .clickable { onOverlayAddText(t) }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                        ) {
                            Text("+ $t", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            FloatingPanelTab.STATS -> {
                val t = state.telemetry
                val healthColor = when (t.streamHealth) {
                    StreamHealthGrade.EXCELLENT -> Color(0xFF10B981)
                    StreamHealthGrade.GOOD -> Color(0xFF00E5FF)
                    StreamHealthGrade.DEGRADED -> Color(0xFFF59E0B)
                    StreamHealthGrade.CRITICAL -> Color(0xFFEF4444)
                    StreamHealthGrade.STANDBY -> Color(0xFF94A3B8)
                }
                Text(
                    text = "Health: ${t.streamHealth.name} · ${t.bitrateKbps} kbps",
                    color = healthColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Game ${t.gameplayFps.roundToInt()} FPS · Stream ${t.streamFps.roundToInt()} FPS · RTT ${t.networkLatencyMs}ms",
                    color = Color.White,
                    fontSize = 10.sp,
                )
                Text(
                    text = "Dropped: ${t.droppedFrames} · Battery ${t.batteryPercent}% · Thermal ${t.thermalStatus.name}",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                )
                // Capture check: are real screen frames arriving from Android? (helps when the game looks black)
                val diag = com.tgk.studio.core.media.capture.CaptureDiagnostics
                var srcFps by remember { mutableStateOf(0) }
                LaunchedEffect(Unit) {
                    var last = diag.sourceFrames.get()
                    var lastT = android.os.SystemClock.elapsedRealtime()
                    while (true) {
                        delay(1_000)
                        val n = diag.sourceFrames.get()
                        val now = android.os.SystemClock.elapsedRealtime()
                        srcFps = ((n - last) * 1000f / (now - lastT).coerceAtLeast(1L)).roundToInt()
                        last = n
                        lastT = now
                    }
                }
                val visible = when (diag.contentVisible) {
                    true -> "yes"
                    false -> "NO (Android hides it)"
                    null -> "n/a"
                }
                Text(
                    text = "Capture: Android sends $srcFps fps · app visible: $visible · buf ${diag.masterWidth}x${diag.masterHeight} · rot90=${diag.texRotated90} · screenHidden=${diag.screenHidden} · glErr=${diag.lastGlError}",
                    color = if ((srcFps == 0 && diag.captureStarted) || diag.screenHidden || diag.lastGlError != 0) Color(0xFFF59E0B) else Color(0xFF94A3B8),
                    fontSize = 10.sp,
                )
            }
        }

        // Prism-style bottom icon bar: End/Stop, Mic, one icon per tab, Open TGK
        var confirmEnd by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (liveSinceMs != null) {
                BarIcon(
                    icon = Icons.Filled.Stop,
                    tint = Color.White,
                    bg = Color(0xFFEF4444),
                    onClick = {
                        if (confirmEnd) {
                            confirmEnd = false
                            onStopLive()
                        } else {
                            confirmEnd = true
                        }
                    },
                )
            }
            BarIcon(
                icon = if (state.isMicEffectivelyMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                tint = if (state.isMicEffectivelyMuted) Color(0xFFF59E0B) else Color.White,
                bg = Color(0x33FFFFFF),
                onClick = onToggleMicMute,
            )
            FloatingPanelTab.entries.filter { it !in hiddenTabs }.forEach { tab ->
                BarIcon(
                    icon = when (tab) {
                        FloatingPanelTab.CONTROLS -> Icons.Filled.Dashboard
                        FloatingPanelTab.AUDIO -> Icons.Filled.Tune
                        FloatingPanelTab.SCENES -> Icons.Filled.Layers
                        FloatingPanelTab.CHAT -> Icons.Filled.Chat
                        FloatingPanelTab.OVERLAYS -> Icons.Filled.Widgets
                        FloatingPanelTab.STATS -> Icons.Filled.BarChart
                    },
                    tint = if (activeTab == tab) Color.Black else Color.White,
                    bg = if (activeTab == tab) Color(0xFFE2FF00) else Color(0x33FFFFFF),
                    onClick = { onSelectTab(tab) },
                )
            }
            BarIcon(
                icon = Icons.Filled.Settings,
                tint = Color.White,
                bg = Color(0x33FFFFFF),
                onClick = onReturnToStudio,
            )
        }
        if (confirmEnd && liveSinceMs != null) {
            Text(
                text = TgkI18n.t("Tap the red button again to end the live", "Live band karne ke liye laal button dobara dabao"),
                color = Color(0xFFFCA5A5),
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun BarIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, bg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

private fun formatElapsed(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

private const val CHAT_MIN_W_PX = 280
private const val CHAT_MIN_H_PX = 160

/** Finger drag measured in raw screen pixels, so it stays smooth while the window itself moves under the finger. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.rawDrag(onDelta: (Float, Float) -> Unit, onEnd: () -> Unit): Modifier = composed {
    val last = remember { floatArrayOf(0f, 0f) }
    val deltaNow by rememberUpdatedState(onDelta)
    val endNow by rememberUpdatedState(onEnd)
    pointerInteropFilter { ev ->
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { last[0] = ev.rawX; last[1] = ev.rawY; true }
            android.view.MotionEvent.ACTION_MOVE -> {
                deltaNow(ev.rawX - last[0], ev.rawY - last[1])
                last[0] = ev.rawX
                last[1] = ev.rawY
                true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { endNow(); true }
            else -> false
        }
    }
}

@Composable
private fun GameChatOverlay(
    interaction: com.tgk.studio.domain.interaction.VtuberAndInteractionManager,
    appContext: Context,
    editing: Boolean,
    onMove: (Float, Float) -> Unit,
    onResize: (Float, Float) -> Unit,
    onGestureEnd: () -> Unit,
    onDone: () -> Unit,
) {
    val chat by interaction.state.collectAsState()
    var enabled by remember { mutableStateOf(com.tgk.studio.core.ui.settings.TgkSettings.chatOnGame(appContext)) }
    var opacity by remember { mutableStateOf(com.tgk.studio.core.ui.settings.TgkSettings.chatOpacity(appContext)) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val firstSeenMs = remember { mutableMapOf<String, Long>() }
    LaunchedEffect(Unit) {
        while (true) {
            enabled = com.tgk.studio.core.ui.settings.TgkSettings.chatOnGame(appContext)
            opacity = com.tgk.studio.core.ui.settings.TgkSettings.chatOpacity(appContext)
            nowMs = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val real = chat.chatMessages.filter { !it.isRemovedByModeration }.takeLast(8).filter { m ->
        val seen = firstSeenMs.getOrPut(m.id) { nowMs }
        editing || (nowMs - seen) <= 20_000L
    }
    // Keep map bounded.
    if (firstSeenMs.size > 120) {
        val keepIds = chat.chatMessages.takeLast(40).map { it.id }.toSet()
        firstSeenMs.keys.retainAll(keepIds)
    }
    if ((!enabled && !editing) || (real.isEmpty() && !editing)) return
    val lime = Color(0xFFE2FF00)
    Box(Modifier.fillMaxSize()) {
        if (editing) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(2.dp, lime, RoundedCornerShape(12.dp))
                    .rawDrag(onMove, onGestureEnd),
            )
        }
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (real.isEmpty() && editing) {
                listOf(
                    Triple("YT", Color(0xFFFF4B4B), "Viewer: " + TgkI18n.t("Chat will show here", "Chat yahan dikhegi")),
                    Triple("TGK", lime, TgkI18n.t("Drag me, pull the corner", "Mujhe hilao, kona kheencho")),
                ).forEach { (badge, bColor, msg) ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF000000).copy(alpha = opacity))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            badge,
                            color = bColor,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(msg, color = Color.White, fontSize = 12.sp, maxLines = 2)
                    }
                }
            } else {
                real.forEach { m ->
                    val bColor = when (m.platform) {
                        com.tgk.studio.domain.interaction.ChatPlatformSource.YOUTUBE -> Color(0xFFFF4B4B)
                        com.tgk.studio.domain.interaction.ChatPlatformSource.FACEBOOK_LIVE -> Color(0xFF4C9BFF)
                        com.tgk.studio.domain.interaction.ChatPlatformSource.TWITCH -> Color(0xFFAB7BFF)
                        else -> Color(0xFF00E5FF)
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF000000).copy(alpha = opacity))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            m.sourceBadgeLabel(),
                            color = bColor,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(bColor.copy(alpha = 0.22f))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                        Text(
                            "${m.authorName}: ${m.text}",
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 2,
                        )
                    }
                }
            }
        }
        if (editing) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(lime)
                    .clickable(onClick = onDone)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) { Text(TgkI18n.t("Done", "Ho gaya"), color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(40.dp)
                    .rawDrag(onResize, onGestureEnd),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(lime))
            }
        }
    }
}
