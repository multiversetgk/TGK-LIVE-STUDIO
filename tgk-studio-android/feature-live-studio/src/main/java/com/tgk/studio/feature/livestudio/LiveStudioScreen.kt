package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.i18n.TgkI18n
import android.view.SurfaceView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.audio.AudioDeviceCategory
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.streaming.VideoSourceKind

@Composable
fun LiveStudioScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit = {},
    viewModel: LiveStudioViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val screenContext = androidx.compose.ui.platform.LocalContext.current
    val hostView = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(hostView) {
        hostView.keepScreenOn = com.tgk.studio.core.ui.settings.TgkSettings.keepScreenOn(screenContext)
        onDispose { hostView.keepScreenOn = false }
    }
    // After a login-based live ends, show the Stream Ended summary once.
    val endedSummary by viewModel.liveSummary.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(endedSummary) {
        if (endedSummary?.shown == false) onNavigate(TgkRoute.StreamEnded)
    }
    val activeChannels = viewModel.accountLiveState.collectAsStateWithLifecycle().value.sessions.count { it.phase != SessionPhase.FAILED }
    var confirmEnd by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<(() -> Unit)?>(null) }
    confirmEnd?.let { doEnd ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmEnd = null },
            containerColor = com.tgk.studio.core.ui.theme.Prism.GraphiteCard,
            title = {
                Text(
                    if (activeChannels > 1) TgkI18n.t("End Multi-Stream?", "Multi-Stream band karein?") else TgkI18n.t("End the live?", "Live band karein?"),
                    color = com.tgk.studio.core.ui.theme.Prism.TextPrimary,
                )
            },
            text = {
                Text(
                    if (activeChannels > 0) TgkI18n.t("This stops the live on $activeChannels active channel(s).", "$activeChannels active channel par live band ho jayegi.")
                    else TgkI18n.t("The stream will end now.", "Stream abhi band ho jayegi."),
                    color = com.tgk.studio.core.ui.theme.Prism.TextSecondary,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { confirmEnd = null; doEnd() }) {
                    Text(TgkI18n.t("End Live", "Live band karo"), color = com.tgk.studio.core.ui.theme.Prism.BroadcastCrimson)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmEnd = null }) {
                    Text(TgkI18n.t("Cancel", "Nahi"), color = com.tgk.studio.core.ui.theme.Prism.TextSecondary)
                }
            },
        )
    }
    val horizontalPadding = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 14.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 18.dp
        StudioLayoutMode.TABLET_PORTRAIT, StudioLayoutMode.TABLET_LANDSCAPE -> 24.dp
    }

    val micBus = state.audio.inputBuses.firstOrNull { it.busId == AudioStudioState.BUS_MICROPHONE }
    val gameBus = state.audio.inputBuses.firstOrNull { it.busId == AudioStudioState.BUS_INTERNAL_AUDIO }
    val liveCount = state.liveStreamOutputCount
    val micActivityFraction = ((state.micLevelDbfs + 60f) / 60f).coerceIn(0f, 1f)
    val visibleOverlays = state.overlayLayers.filter { it.visible }
    var showHealth by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (showHealth) {
        StreamHealthSheet(
            ui = state,
            acct = viewModel.accountLiveState.collectAsStateWithLifecycle().value,
            viewers = viewModel.liveViewers.collectAsStateWithLifecycle().value,
            sample = viewModel.healthSample.collectAsStateWithLifecycle().value,
            chat = viewModel.chatMessages.collectAsStateWithLifecycle().value,
            onPin = viewModel::toggleChatPin,
            onHide = viewModel::hideChatMessage,
            onChatOnVideo = viewModel::setChatOnVideo,
            twitch = viewModel.twitchState.collectAsStateWithLifecycle().value,
            twitchSavedChannel = viewModel.savedTwitchChannel(),
            onTwitchConnect = viewModel::connectTwitchChat,
            onTwitchDisconnect = viewModel::disconnectTwitchChat,
            onDismiss = { showHealth = false },
        )
    }
    var showMixer by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (showMixer) {
        AudioMixerSheet(
            audio = state.audio,
            micLevelDbfs = state.micLevelDbfs,
            live = state.isStreamingLive,
            onSelectMic = viewModel::selectMicrophone,
            onMicVolume = viewModel::setMicVolume,
            onGameVolume = viewModel::setGameAudioVolume,
            onToggleMicMute = viewModel::toggleMicMute,
            onNoiseSuppression = viewModel::setNoiseSuppression,
            onAvSync = viewModel::setAvSync,
            onMonitor = viewModel::setMonitoring,
            onOverlays = { showMixer = false; onNavigate(TgkRoute.Overlays) },
            onScenes = { showMixer = false; onNavigate(TgkRoute.Scenes) },
            onDismiss = { showMixer = false },
        )
    }
    var showWebDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showSceneEditor by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // The Studio tab's "Open Scene edit" button asks for the editor and sends the user here.
    val sceneEditRequested by com.tgk.studio.core.ui.navigation.SceneEditRequest.pending.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(sceneEditRequested) {
        if (sceneEditRequested) {
            showSceneEditor = true
            com.tgk.studio.core.ui.navigation.SceneEditRequest.pending.value = false
        }
    }
    if (showWebDialog) {
        WebOverlayDialog(
            onAdd = { t, src, w, h -> viewModel.addWebOverlay(t, src, w, h); showWebDialog = false },
            onDismiss = { showWebDialog = false },
        )
    }
    val pickImage = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri -> if (uri != null) viewModel.addImageOverlay(uri) }
    val pickThumb = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri -> if (uri != null) viewModel.setLiveThumbnail(uri) }
    if (showSceneEditor) {
        SceneEditorDialog(
            viewModel = viewModel,
            state = state,
            onPickImage = { pickImage.launch("image/*") },
            onClose = { showSceneEditor = false },
        )
    }

    if (state.controls.showGameDialog) {
        val apps by viewModel.installedApps.collectAsStateWithLifecycle()
        GamePickerDialog(
            apps = apps,
            onPick = viewModel::pickGame,
            onSkip = viewModel::skipGamePick,
            onDismiss = viewModel::dismissGameDialog,
        )
    }

    var showAdvanced by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showMore by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    // Prism style: the LIVE tab opens on a clean "Ready" launcher; the preparation page sits behind it.
    var launched by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var classic by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val sessionActive = state.isStreamingLive || state.isRecording || activeChannels > 0
    if (!launched && !sessionActive) {
        LiveLauncher(
            state = state,
            viewModel = viewModel,
            onReady = { launched = true },
            onNavigate = onNavigate,
            onOpenSceneEditor = { showSceneEditor = true },
        )
        return
    }

    // A running live always opens on the clean live screen; "More" can still open the full panel.
    androidx.compose.runtime.LaunchedEffect(sessionActive) { if (sessionActive) classic = false }

    // Prism style page behind "Ready": channel cards + Go Live. "More options" opens the full classic panel below.
    if (!sessionActive && !classic) {
        LivePrepare(
            state = state,
            viewModel = viewModel,
            onCancel = { launched = false },
            onMoreOptions = { classic = true },
            onNavigate = onNavigate,
            onPickThumbnail = { pickThumb.launch("image/*") },
        )
        return
    }

    if (sessionActive && !classic) {
        LiveRunning(
            state = state,
            viewModel = viewModel,
            onEnd = {
                val action: () -> Unit = when {
                    activeChannels > 0 -> viewModel::stopAccountLive
                    state.isStreamingLive -> viewModel::toggleStreaming
                    else -> viewModel::toggleLocalRecording
                }
                if (com.tgk.studio.core.ui.settings.TgkSettings.confirmStop(screenContext)) confirmEnd = action else action()
            },
            onChat = { showHealth = true },
            onAudio = { showMixer = true },
            onMore = { classic = true },
        )
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(horizontal = horizontalPadding, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (classic) {
            item {
                TextButton(onClick = { classic = false }) {
                    Text(TgkI18n.t("‹ Back", "‹ Wapas"), color = TgkPalette.TextSecondary)
                }
            }
        }
        // Login se Go Live sabse upar (Prism jaisa easy); stream-key wala system alag, neeche.
        // Honest status / error / permission banner
        state.controls.statusNotice?.let { notice ->
            item {
                Surface(
                    color = TgkPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, TgkPalette.SignalWarning),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::dismissNotice) {
                            Text("OK", color = TgkPalette.NeonCyan)
                        }
                    }
                }
            }
        }

        // Real Native Android Dual Landscape 16:9 + Portrait 9:16 Video Preview Surfaces
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(
                    1.dp,
                    if (state.isStreamingLive) TgkPalette.SignalLive else TgkPalette.BorderHairline,
                ),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Telemetry HUD Strip: FPS, Bitrate, Dropped Frames, Recording, Network
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = if (state.isStreamingLive) "LIVE · $liveCount output(s)" else "PREVIEW · OFFLINE",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (state.isStreamingLive) TgkPalette.SignalLive else TgkPalette.NeonCyan,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${state.controls.resolution.width}x${state.controls.resolution.height} · ${state.controls.fps} FPS · ${state.controls.bitrateKbps} kbps",
                                style = MaterialTheme.typography.labelSmall,
                                color = TgkPalette.TextSecondary,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Drops: ${state.totalDroppedFrames} · Net: ${state.networkHealthLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.totalDroppedFrames > 0) TgkPalette.SignalWarning else TgkPalette.TextPrimary,
                            )
                            Text(
                                text = if (state.isRecording) "REC ● ${"%.1f".format(state.recordingBytes / 1_048_576.0)} MB" else "REC: STANDBY",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.isRecording) TgkPalette.SignalLive else TgkPalette.TextSecondary,
                            )
                        }
                    }

                    if (showMore) {
                    // Preview Mode Selector (Dual 16:9 + 9:16 / Landscape / Portrait)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            PreviewLayoutMode.DUAL_LANDSCAPE_AND_PORTRAIT to "Dual 16:9 + 9:16",
                            PreviewLayoutMode.LANDSCAPE_ONLY to "16:9",
                            PreviewLayoutMode.PORTRAIT_ONLY to "9:16",
                        ).forEach { (mode, label) ->
                            val selected = state.controls.previewLayoutMode == mode
                            OutlinedButton(
                                onClick = { viewModel.selectPreviewLayoutMode(mode) },
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                                ),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                                )
                            }
                        }
                    }

                    }
                    // Real preview on/off + live stream health (what the platform is actually receiving)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedButton(
                            onClick = { if (state.isMasterRunning) viewModel.stopPreview() else viewModel.startPreview() },
                            enabled = !(state.isStreamingLive || state.isRecording) || !state.isMasterRunning,
                            border = BorderStroke(1.dp, TgkPalette.NeonCyan),
                        ) {
                            Text(
                                text = if (state.isMasterRunning) TgkI18n.t("Stop preview", "Preview band karo") else TgkI18n.t("Start preview (camera/screen on)", "Preview shuru karo (camera/screen on)"),
                                style = MaterialTheme.typography.labelSmall,
                                color = TgkPalette.NeonCyan,
                            )
                        }
                        state.streamHealth.forEach { line ->
                            val color = when (line.severity) {
                                HealthSeverity.OK -> TgkPalette.SignalNominal
                                HealthSeverity.INFO -> TgkPalette.TextSecondary
                                HealthSeverity.WARNING -> TgkPalette.SignalWarning
                                HealthSeverity.CRITICAL -> TgkPalette.SignalCritical
                            }
                            Text(
                                text = "${line.name}: ${line.message}",
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (line.detail.isNotBlank()) {
                                Text(line.detail, style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary)
                            }
                        }
                    }

                    // Native SurfaceView Render Targets
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.controls.previewLayoutMode != PreviewLayoutMode.PORTRAIT_ONLY) {
                            Box(
                                modifier = Modifier
                                    .weight(2f)
                                    .aspectRatio(16f / 9f)
                                    .background(TgkPalette.SurfaceSubtle),
                            ) {
                                ScenePreviewSurface(
                                    previewId = "landscape",
                                    controller = viewModel.previewController,
                                    sceneRunning = state.isMasterRunning,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                OverlayEditCanvas(
                                    layers = visibleOverlays,
                                    selectedId = state.controls.selectedOverlayId,
                                    onSelect = viewModel::selectOverlay,
                                    onTransform = viewModel::transformSelectedOverlay,
                                    drawContent = !state.isMasterRunning,
                                    onGestureEnd = viewModel::endOverlayGesture,
                    onToggleLock = viewModel::toggleOverlayLock,
                                    guideVertical = state.controls.snapGuideVertical,
                                    guideHorizontal = state.controls.snapGuideHorizontal,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Text(
                                    text = "16:9 LANDSCAPE · ${visibleOverlays.size} overlay(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TgkPalette.NeonCyan,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp),
                                )
                            }
                        }

                        if (state.controls.previewLayoutMode != PreviewLayoutMode.LANDSCAPE_ONLY) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(9f / 16f)
                                    .background(TgkPalette.SurfaceSubtle),
                            ) {
                                ScenePreviewSurface(
                                    previewId = "portrait",
                                    controller = viewModel.previewController,
                                    sceneRunning = state.isMasterRunning,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Text(
                                    text = "9:16 PORTRAIT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TgkPalette.AccentPurple,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp),
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showSceneEditor = true },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                        border = BorderStroke(1.dp, TgkPalette.NeonCyan),
                    ) { Text(TgkI18n.t("Scene edit (full screen)", "Scene edit (poori screen)"), color = TgkPalette.NeonCyan) }

                    if (showMore || state.controls.selectedOverlayId != null) {
                    OverlayToolbar(
                        onScreenFit = viewModel::fitScreenLayer,
                        layers = state.overlayLayers,
                        selectedId = state.controls.selectedOverlayId,
                        onAddText = { viewModel.addTextOverlay("Mera text") },
                        onAddImage = { pickImage.launch("image/*") },
                        onAddWeb = { showWebDialog = true },
                        onDuplicate = viewModel::duplicateSelectedOverlay,
                        onFront = { viewModel.moveSelectedOverlayOrder(1) },
                        onBack = { viewModel.moveSelectedOverlayOrder(-1) },
                        onCenter = {
                            val id = state.controls.selectedOverlayId
                            if (id != null) viewModel.updateOverlay(id) { l ->
                                l.copy(
                                    positionXPercent = (100f - l.widthPercent * l.scale) / 2f,
                                    positionYPercent = (100f - l.heightPercent * l.scale) / 2f,
                                )
                            }
                        },
                        onDelete = { state.controls.selectedOverlayId?.let(viewModel::removeOverlay) },
                        onUpdate = viewModel::updateOverlay,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )

                    }
                    if (showMore || state.isStreamingLive) {
                    // Live Microphone Activity Meter
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Microphone Activity",
                                style = MaterialTheme.typography.labelSmall,
                                color = TgkPalette.TextSecondary,
                            )
                            Text(
                                text = if (micBus?.isMuted == true) "MUTED" else "${"%.1f".format(state.micLevelDbfs)} dBFS",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (micBus?.isMuted == true) TgkPalette.SignalCritical else TgkPalette.NeonCyan,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { if (micBus?.isMuted == true) 0f else micActivityFraction },
                            color = TgkPalette.NeonCyan,
                            trackColor = TgkPalette.SurfaceSubtle,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    }
                    // Primary Broadcast + Camera Toggle + Mic Mute + Recording + Chat Toggle Bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showMore || state.isStreamingLive) {
                            Button(
                                onClick = {
                                    if (state.isStreamingLive && com.tgk.studio.core.ui.settings.TgkSettings.confirmStop(screenContext)) {
                                        confirmEnd = viewModel::toggleStreaming
                                    } else {
                                        viewModel.toggleStreaming()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (state.isStreamingLive) TgkPalette.SignalCritical else TgkPalette.NeonCyan,
                                    contentColor = if (state.isStreamingLive) TgkPalette.TextPrimary else TgkPalette.OnNeonCyan,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = if (state.isStreamingLive) "End Stream" else "Start (stream key se)",
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            }
                            OutlinedButton(
                                onClick = viewModel::toggleLocalRecording,
                                border = BorderStroke(
                                    1.dp,
                                    if (state.isRecording) TgkPalette.SignalLive else TgkPalette.BorderHairline,
                                ),
                            ) {
                                Text(
                                    text = if (state.isRecording) "Stop REC" else "Record",
                                    color = if (state.isRecording) TgkPalette.SignalLive else TgkPalette.TextPrimary,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = viewModel::toggleMicMute,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = if (micBus?.isMuted == true) "Unmute" else "Mute Mic",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (micBus?.isMuted == true) TgkPalette.SignalCritical else TgkPalette.NeonCyan,
                                )
                            }
                            OutlinedButton(
                                onClick = viewModel::toggleCameraEnabled,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = if (state.controls.cameraEnabled) "Cam On" else "Cam Off",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.controls.cameraEnabled) TgkPalette.NeonCyan else TgkPalette.SignalWarning,
                                )
                            }
                            OutlinedButton(
                                onClick = viewModel::addMarker,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = if (state.controls.markersMs.isEmpty()) "Marker" else "Marker (${state.controls.markersMs.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TgkPalette.NeonCyan,
                                )
                            }
                            OutlinedButton(
                                onClick = viewModel::toggleTorch,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = if (state.controls.torchOn) "Flash On" else "Flash",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.controls.torchOn) TgkPalette.SignalWarning else TgkPalette.TextPrimary,
                                )
                            }
                            OutlinedButton(
                                onClick = viewModel::flipCameraFacing,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Flip Cam",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TgkPalette.TextPrimary,
                                )
                            }
                            OutlinedButton(
                                onClick = viewModel::toggleChatPanel,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = if (state.controls.showChatPanel) "Hide Chat" else "Chat",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TgkPalette.AccentPurple,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Video Source Selector (Camera Front / Back / Screen Capture)
        item {
            val acct by viewModel.accountLiveState.collectAsStateWithLifecycle()
            val form by viewModel.liveForm.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refreshLiveAccounts() }
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.NeonCyan),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Go Live",
                        style = MaterialTheme.typography.titleMedium,
                        color = TgkPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            VideoSourceKind.SCREEN_CAPTURE to "Game (Screen)",
                            VideoSourceKind.CAMERA_FRONT to "Front Cam",
                            VideoSourceKind.CAMERA_BACK to "Back Cam",
                        ).forEach { (kind, label) ->
                            val sel = state.controls.selectedVideoSource == kind
                            OutlinedButton(
                                onClick = { viewModel.selectVideoSource(kind) },
                                enabled = acct.sessions.isEmpty(),
                                border = BorderStroke(1.dp, if (sel) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                            ) {
                                Text(label, color = if (sel) TgkPalette.NeonCyan else TgkPalette.TextSecondary, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (state.controls.selectedVideoSource == VideoSourceKind.SCREEN_CAPTURE) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Game:", color = TgkPalette.TextSecondary, style = MaterialTheme.typography.labelMedium)
                            listOf(false to "Landscape (aadi)", true to "Portrait (seedhi)").forEach { (portrait, label) ->
                                val sel = state.controls.gamePortrait == portrait
                                OutlinedButton(
                                    onClick = { viewModel.setGameOrientation(portrait) },
                                    enabled = acct.sessions.isEmpty(),
                                    border = BorderStroke(1.dp, if (sel) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                                ) {
                                    Text(label, color = if (sel) TgkPalette.NeonCyan else TgkPalette.TextSecondary, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val qc = state.controls
                        QualityPreset.entries.forEach { preset ->
                            val sel = minOf(qc.resolution.width, qc.resolution.height) == preset.shortHeight &&
                                qc.fps == preset.fps && qc.bitrateKbps == preset.bitrateKbps
                            OutlinedButton(
                                onClick = { viewModel.applyQualityPreset(preset) },
                                enabled = acct.sessions.isEmpty(),
                                border = BorderStroke(1.dp, if (sel) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                            ) {
                                Text(
                                    preset.label + if (preset == viewModel.recommendedPreset) " *" else "",
                                    color = if (sel) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                    var showDest by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    OutlinedButton(onClick = { showDest = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(TgkI18n.t("Channels & stream info", "Channels aur stream info"), color = TgkPalette.NeonCyan)
                    }
                    if (showDest) {
                        DestinationsSheet(
                            accounts = acct.accounts,
                            form = form,
                            qualityLabel = "${minOf(state.controls.resolution.width, state.controls.resolution.height)}p${state.controls.fps}",
                            locked = acct.sessions.isNotEmpty(),
                            onToggle = viewModel::toggleLiveAccount,
                            onTitle = viewModel::setLiveTitle,
                            onDescription = viewModel::setLiveDescription,
                            onPrivacy = viewModel::setLivePrivacy,
                            onMadeForKids = viewModel::setLiveMadeForKids,
                            onLowLatency = viewModel::setLiveLowLatency,
                            onDvr = viewModel::setLiveDvr,
                            onAddRtmp = { showDest = false; onNavigate(TgkRoute.Multistream) },
                            onDismiss = { showDest = false },
                            onPickThumbnail = { pickThumb.launch("image/*") },
                        )
                    }
                    if (acct.accounts.isEmpty()) {
                        Text(
                            text = TgkI18n.t("No account connected. Log in with Google (YouTube) or Facebook in Settings > Accounts, then come back here.", "Koi account connected nahi. Settings > Accounts me Google (YouTube) ya Facebook se login karo, phir yaha wapas aao."),
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                    } else {
                        acct.accounts.forEach { a ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.Checkbox(
                                    checked = a.formKey() in form.selectedKeys,
                                    onCheckedChange = { viewModel.toggleLiveAccount(a) },
                                    enabled = acct.sessions.isEmpty(),
                                )
                                Text(
                                    text = (if (a.platform == com.tgk.studio.domain.multioutput.DestinationPlatform.YOUTUBE) "YouTube · " else "Facebook · ") + a.name,
                                    color = TgkPalette.TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                    if (showMore) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(TgkI18n.t("Auto quality", "Auto quality (khud set)"), color = TgkPalette.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (state.controls.autoQualityPercent < 100) TgkI18n.t("Phone is hot: bitrate at ${state.controls.autoQualityPercent}%", "Phone garam: bitrate ${state.controls.autoQualityPercent}% par")
                                else TgkI18n.t("Bitrate drops by itself when the phone is hot and returns when it cools", "Phone garam ho to bitrate khud kam, thanda ho to wapas"),
                                color = TgkPalette.TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = state.controls.autoQuality,
                            onCheckedChange = viewModel::setAutoQuality,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(TgkI18n.t("Show chat on video", "Video par chat dikhao"), color = TgkPalette.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                TgkI18n.t("Viewers' chat appears on the stream video (change its position in Scene edit)", "Viewers ki chat stream ke video par aayegi (Scene edit me jagah badlo)"),
                                color = TgkPalette.TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = state.controls.chatOnVideo,
                            onCheckedChange = viewModel::setChatOnVideo,
                        )
                    }
                    }
                    if (acct.sessions.isEmpty()) {
                        androidx.compose.material3.OutlinedTextField(
                            value = form.title,
                            onValueChange = viewModel::setLiveTitle,
                            label = { Text(TgkI18n.t("Live title (empty = TGK Live)", "Live ka title (khali = TGK Live)")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (showMore) {
                        androidx.compose.material3.OutlinedTextField(
                            value = form.description,
                            onValueChange = viewModel::setLiveDescription,
                            label = { Text(TgkI18n.t("Description (optional)", "Description (optional)")) },
                            minLines = 1,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { pickThumb.launch("image/*") }) {
                                Text(if (form.thumbnailPath == null) TgkI18n.t("Choose thumbnail (optional)", "Thumbnail chuno (optional)") else TgkI18n.t("Change thumbnail", "Thumbnail badlo"))
                            }
                            if (form.thumbnailPath != null) {
                                Text(TgkI18n.t("Selected \u2713", "Chuna hua \u2713"), color = TgkPalette.NeonCyan, style = MaterialTheme.typography.labelMedium)
                                androidx.compose.material3.TextButton(onClick = viewModel::clearLiveThumbnail) { Text(TgkI18n.t("Remove", "Hatao")) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                com.tgk.studio.domain.platform.BroadcastPrivacy.PUBLIC to "Public",
                                com.tgk.studio.domain.platform.BroadcastPrivacy.UNLISTED to "Unlisted",
                                com.tgk.studio.domain.platform.BroadcastPrivacy.PRIVATE to "Private",
                            ).forEach { (priv, label) ->
                                val sel = form.privacy == priv
                                OutlinedButton(
                                    onClick = { viewModel.setLivePrivacy(priv) },
                                    border = BorderStroke(1.dp, if (sel) TgkPalette.ElectricBlue else TgkPalette.BorderHairline),
                                ) { Text(label, color = if (sel) TgkPalette.ElectricBlue else TgkPalette.TextSecondary) }
                            }
                        }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(
                                checked = form.alsoVertical,
                                onCheckedChange = viewModel::setLiveAlsoVertical,
                            )
                            Text(
                                text = TgkI18n.t("Also go live in 9:16 vertical (YouTube only, creates a separate video)", "9:16 vertical live bhi (sirf YouTube, alag video banta hai)"),
                                color = TgkPalette.TextSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        androidx.compose.material3.Button(
                            onClick = viewModel::goLiveWithAccounts,
                            enabled = !acct.working && acct.accounts.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = TgkPalette.NeonCyan,
                                contentColor = TgkPalette.OnNeonCyan,
                            ),
                        ) { Text(if (acct.working) TgkI18n.t("Creating the broadcast…", "Broadcast ban raha hai…") else "Go Live (login se)") }
                    } else {
                        acct.sessions.forEach { sess ->
                            val color = when (sess.phase) {
                                SessionPhase.LIVE -> TgkPalette.SignalLive
                                SessionPhase.FAILED -> TgkPalette.SignalCritical
                                else -> TgkPalette.NeonCyan
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(sess.label, color = TgkPalette.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                Text(sess.message, color = color, style = MaterialTheme.typography.labelMedium)
                                sess.watchUrl?.let {
                                    Text(it, color = TgkPalette.TextSecondary, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        androidx.compose.material3.Button(
                            onClick = {
                                if (com.tgk.studio.core.ui.settings.TgkSettings.confirmStop(screenContext)) {
                                    confirmEnd = viewModel::stopAccountLive
                                } else {
                                    viewModel.stopAccountLive()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = TgkPalette.SignalCritical,
                                contentColor = TgkPalette.TextPrimary,
                            ),
                        ) { Text(TgkI18n.t("End live", "Live band karo (End)")) }
                    }
                    acct.notice?.let {
                        Text(it, color = TgkPalette.SignalCritical, style = MaterialTheme.typography.bodySmall)
                    }
                    if (showMore) {
                    Text(
                        text = TgkI18n.t("Game live: choose \"Game (Screen)\", pick the game below, then tap Go Live. In screen capture choose \"Single app\" (open the game first) or \"Entire screen\". * = recommended for this phone. The app creates the stream key itself and never shows it.", "Game live: \"Game (Screen)\" chuno, neeche game select karo, phir Go Live. Screen capture me \"Single app\" chuno (game pehle khol lo) ya \"Entire screen\". * = is phone ke liye recommended. Stream key app khud banata hai, kabhi dikhata nahi."),
                        style = MaterialTheme.typography.labelSmall,
                        color = TgkPalette.TextSecondary,
                    )
                    }
                    androidx.compose.material3.TextButton(
                        onClick = { showMore = !showMore },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (showMore) TgkI18n.t("Fewer options", "Kam options") else TgkI18n.t("More options (facecam, overlays, audio, RTMP...)", "Aur options (facecam, overlays, audio, RTMP...)"),
                            color = TgkPalette.TextSecondary,
                        )
                    }
                }
            }
        }

        if (showMore) item {
            Text(
                text = TgkI18n.t("Live with a stream key (separate, advanced): preview + Start button below", "Stream key se live (alag, advanced): neeche ke preview + Start button"),
                style = MaterialTheme.typography.labelSmall,
                color = TgkPalette.TextSecondary,
            )
        }
        item {
            val audioNotice by viewModel.audioNotice.collectAsStateWithLifecycle()
            audioNotice?.let { msg ->
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.SignalWarning),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Audio: $msg",
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.SignalWarning,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        item {
            val acct by viewModel.accountLiveState.collectAsStateWithLifecycle()
            val chat by viewModel.chatMessages.collectAsStateWithLifecycle()
            if (acct.sessions.isNotEmpty()) {
                OutlinedButton(onClick = { showHealth = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(TgkI18n.t("Stream Health & Chat", "Stream Health aur Chat"), color = TgkPalette.NeonCyan)
                }
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = TgkI18n.t("Live chat (all platforms + both streams in one place)", "Live chat (sab platform + dono stream ek jagah)"),
                            style = MaterialTheme.typography.titleMedium,
                            color = TgkPalette.TextPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        acct.chatStatus?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = TgkPalette.SignalWarning)
                        }
                        if (chat.isEmpty()) {
                            Text(
                                text = TgkI18n.t("No messages yet. Viewers' chat will appear here once you are live.", "Abhi koi message nahi. Live hone ke baad viewers ki chat yahan aayegi."),
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.TextSecondary,
                            )
                        } else {
                            val labelByChat = acct.sessions.mapNotNull { sess -> sess.liveChatId?.let { it to sess.label } }.toMap()
                            chat.takeLast(12).forEach { m ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val src = m.platform.shortTag()
                                    val where = labelByChat[m.platformAccountId]?.let { if (it.contains("· ")) it.substringAfterLast("· ") else "16:9" }
                                    Text(
                                        text = if (where != null) "$src $where" else src,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TgkPalette.TextSecondary,
                                    )
                                    Text(
                                        text = m.authorName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (m.isOwner || m.isModerator) TgkPalette.NeonCyan else TgkPalette.AccentPurple,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = m.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TgkPalette.TextPrimary,
                                        maxLines = 2,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }


        if (showMore) item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Video Capture Source",
                        style = MaterialTheme.typography.titleSmall,
                        color = TgkPalette.TextPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            VideoSourceKind.CAMERA_BACK to "Back Cam",
                            VideoSourceKind.CAMERA_FRONT to "Front Cam",
                            VideoSourceKind.SCREEN_CAPTURE to "Screen Capture",
                        ).forEach { (kind, label) ->
                            val selected = state.controls.selectedVideoSource == kind
                            OutlinedButton(
                                onClick = { viewModel.selectVideoSource(kind) },
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                                ),
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Resolution, Orientation, FPS & Bitrate Controls
        if (state.controls.selectedVideoSource == VideoSourceKind.SCREEN_CAPTURE) {
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(TgkI18n.t("Which game do you want to stream?", "Kaunsa game live karna hai?"), style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = state.controls.selectedGame?.let { "Game: ${it.label}. Go Live dabane par ye game khud khul jayega." }
                                ?: if (state.controls.skipGamePick) TgkI18n.t("The entire screen will go live (no game selected).", "Poori screen live hogi (koi game select nahi).") else TgkI18n.t("No game selected yet.", "Abhi koi game select nahi hai."),
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.openGamePicker() },
                                border = BorderStroke(1.dp, TgkPalette.NeonCyan),
                            ) { Text(if (state.controls.selectedGame == null) TgkI18n.t("Choose game", "Game chuno") else TgkI18n.t("Change game", "Game badlo"), color = TgkPalette.NeonCyan) }
                            if (state.controls.selectedGame != null) {
                                TextButton(onClick = viewModel::clearGame) { Text(TgkI18n.t("Remove", "Hatao"), color = TgkPalette.SignalCritical) }
                            }
                        }
                    }
                }
            }
        }

        if (showMore) item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = TgkI18n.t("Facecam (your camera over the game)", "Facecam (game ke upar apna camera)"),
                            style = MaterialTheme.typography.titleSmall,
                            color = TgkPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        androidx.compose.material3.Switch(
                            checked = state.controls.facecamOn,
                            onCheckedChange = { viewModel.setFacecam(it) },
                        )
                    }
                    if (state.controls.facecamOn) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = viewModel::rotateFacecam) { Text("Rotate ${state.controls.facecamRotation}°") }
                            OutlinedButton(onClick = viewModel::toggleFacecamMirror) {
                                Text(if (state.controls.facecamMirror) "Mirror ON" else "Mirror OFF")
                            }
                            OutlinedButton(onClick = viewModel::flipFacecamCamera) {
                                Text(if (state.controls.facecamFront) "Front" else "Back")
                            }
                        }
                    }
                    Text(
                        text = TgkI18n.t("Drag/resize the Facecam in Scene edit (separate position for 16:9 and 9:16). If the camera looks upside down or tilted, tap Rotate.", "Scene edit me Facecam ko drag/resize karo (16:9 aur 9:16 me alag jagah). Camera ulta/tedha dikhe to Rotate dabao."),
                        style = MaterialTheme.typography.labelSmall,
                        color = TgkPalette.TextSecondary,
                    )
                }
            }
        }

        if (showMore) item {
            OutlinedButton(
                onClick = { showAdvanced = !showAdvanced },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
            ) {
                Text(
                    if (showAdvanced) TgkI18n.t("Close advanced settings", "Advanced settings band karo") else "Advanced settings (quality, audio, overlays, scenes, stream key)",
                    color = TgkPalette.TextSecondary,
                )
            }
        }
        if (showMore && showAdvanced) {
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Encoding & Broadcast Profile",
                            style = MaterialTheme.typography.titleSmall,
                            color = TgkPalette.TextPrimary,
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                OutputOrientation.LANDSCAPE_16_9 to "16:9 Landscape",
                                OutputOrientation.PORTRAIT_9_16 to "9:16 Portrait",
                            ).forEach { (orient, label) ->
                                val selected = state.controls.orientation == orient
                                OutlinedButton(
                                    onClick = { viewModel.selectOrientation(orient) },
                                    border = BorderStroke(1.dp, if (selected) TgkPalette.ElectricBlue else TgkPalette.BorderHairline),
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) TgkPalette.ElectricBlue else TgkPalette.TextSecondary,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }

                        Text(
                            text = "Quick quality (ek tap)",
                            style = MaterialTheme.typography.labelMedium,
                            color = TgkPalette.TextSecondary,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val c = state.controls
                            QualityPreset.entries.forEach { preset ->
                                val selected = minOf(c.resolution.width, c.resolution.height) == preset.shortHeight &&
                                    c.fps == preset.fps && c.bitrateKbps == preset.bitrateKbps
                                OutlinedButton(
                                    onClick = { viewModel.applyQualityPreset(preset) },
                                    border = BorderStroke(1.dp, if (selected) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                                ) {
                                    Text(
                                        preset.label + if (preset == viewModel.recommendedPreset) " *" else "",
                                        color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                                    )
                                }
                            }
                        }
                        Text(
                            text = TgkI18n.t("* = recommended for this phone (${viewModel.recommendedPreset.label}: ${viewModel.recommendedPreset.hint}). ", "* = is phone ke liye recommended (${viewModel.recommendedPreset.label}: ${viewModel.recommendedPreset.hint}). ") +
                                TgkI18n.t("1080p60 can heat up or drop frames on a mid-range phone.", "1080p60 mid-range phone par garam ya frame-drop kar sakta hai."),
                            style = MaterialTheme.typography.labelSmall,
                            color = TgkPalette.TextMuted,
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val presets = if (state.controls.orientation == OutputOrientation.PORTRAIT_9_16) {
                                listOf(
                                    OutputResolution.SD_540P_PORTRAIT to "540p",
                                    OutputResolution.HD_720P_PORTRAIT to "720p",
                                    OutputResolution.FHD_1080P_PORTRAIT to "1080p",
                                )
                            } else {
                                listOf(
                                    OutputResolution.SD_540P_LANDSCAPE to "540p",
                                    OutputResolution.HD_720P_LANDSCAPE to "720p",
                                    OutputResolution.FHD_1080P_LANDSCAPE to "1080p",
                                )
                            }
                            presets.forEach { (res, label) ->
                                val selected = state.controls.resolution == res
                                OutlinedButton(
                                    onClick = { viewModel.selectResolution(res) },
                                    border = BorderStroke(1.dp, if (selected) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                                ) {
                                    Text(label, color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextSecondary)
                                }
                            }

                            listOf(30, 60).forEach { fps ->
                                val selected = state.controls.fps == fps
                                OutlinedButton(
                                    onClick = { viewModel.selectFps(fps) },
                                    border = BorderStroke(1.dp, if (selected) TgkPalette.AccentPurple else TgkPalette.BorderHairline),
                                ) {
                                    Text("${fps}fps", color = if (selected) TgkPalette.AccentPurple else TgkPalette.TextSecondary)
                                }
                            }
                        }

                        Text(
                            text = "Target Video Bitrate: ${state.controls.bitrateKbps} kbps",
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                        Slider(
                            value = state.controls.bitrateKbps.toFloat(),
                            onValueChange = { viewModel.selectBitrateKbps(it.toInt()) },
                            valueRange = 1500f..12000f,
                        )
                    }
                }
            }

            // Docked Audio Mixer & Microphone Selection
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Live Audio Mixer",
                                style = MaterialTheme.typography.titleSmall,
                                color = TgkPalette.TextPrimary,
                            )
                            OutlinedButton(onClick = viewModel::toggleMicMute) {
                                Text(
                                    text = if (micBus?.isMuted == true) "Unmute Mic" else "Mute Mic",
                                    color = if (micBus?.isMuted == true) TgkPalette.SignalCritical else TgkPalette.NeonCyan,
                                )
                            }
                        }

                        val mics = state.audio.inputDevices.filter {
                            it.category != AudioDeviceCategory.INTERNAL_DEVICE_AUDIO && it.isConnected
                        }
                        if (mics.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                mics.take(3).forEach { mic ->
                                    val selected = state.audio.selectedMicDeviceId == mic.deviceId
                                    OutlinedButton(
                                        onClick = { viewModel.selectMicrophone(mic.deviceId) },
                                        border = BorderStroke(1.dp, if (selected) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                                    ) {
                                        Text(
                                            text = mic.displayName.take(18),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedButton(onClick = { showMixer = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(TgkI18n.t("Open Audio Mixer", "Audio Mixer kholo"), color = TgkPalette.NeonCyan)
                        }
                        Text(
                            text = "Microphone Volume: ${micBus?.volumePercent ?: 100}% (${"%.1f".format(micBus?.rmsDbfs ?: -96f)} dBFS)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                        Slider(
                            value = (micBus?.volumePercent ?: 100).toFloat(),
                            onValueChange = { viewModel.setMicVolume(it.toInt()) },
                            valueRange = 0f..150f,
                        )
                        val voice by viewModel.voicePreset.collectAsStateWithLifecycle()
                        Text(
                            text = TgkI18n.t("Voice", "Awaaz") + when (voice) {
                                "CLEAR" -> ": " + TgkI18n.t("clean, steady voice", "saaf, barabar awaaz")
                                "STUDIO" -> ": " + TgkI18n.t("warm studio sound", "studio jaisi awaaz")
                                "LOUD" -> ": " + TgkI18n.t("loud and punchy for gaming", "gaming ke liye tez aur dumdaar")
                                else -> ": " + TgkI18n.t("off (raw mic)", "band (seedha mic)")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("OFF" to "Off", "CLEAR" to "Clear", "STUDIO" to "Studio", "LOUD" to "Loud").forEach { (key, label) ->
                                androidx.compose.material3.FilterChip(
                                    selected = voice == key,
                                    onClick = { viewModel.setVoicePreset(key) },
                                    label = { Text(label) },
                                )
                            }
                        }

                        Text(
                            text = "Internal / Game Audio: ${gameBus?.volumePercent ?: 85}% ${if (gameBus?.isAvailable == false) "(Requires Android 10+ & Screen Capture)" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                        Slider(
                            value = (gameBus?.volumePercent ?: 85).toFloat(),
                            onValueChange = { viewModel.setGameAudioVolume(it.toInt()) },
                            enabled = gameBus?.isAvailable == true,
                            valueRange = 0f..150f,
                        )
                    }
                }
            }

            item {
                OverlayEditorPanel(
                    layers = state.overlayLayers,
                    onUpdate = viewModel::updateOverlay,
                    onRemove = viewModel::removeOverlay,
                    onAddText = viewModel::addTextOverlay,
                )
            }

            // Connected Destinations Live Status Strip
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Connected Destinations (${state.multiOutput.destinations.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = TgkPalette.TextPrimary,
                        )
                        if (state.multiOutput.destinations.isEmpty()) {
                            Text(
                                text = "No destinations configured yet. Add YouTube, Facebook Live, or Custom RTMP in Multi-Stream.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.TextSecondary,
                            )
                        } else {
                            state.multiOutput.destinations.forEach { dest ->
                                val status = state.multiOutput.statuses[dest.id]
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${dest.displayName} (${dest.profile.orientation.name})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TgkPalette.TextPrimary,
                                    )
                                    Text(
                                        text = status?.javaClass?.simpleName ?: "Idle",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (status is OutputConnectionStatus.Live) TgkPalette.SignalLive else TgkPalette.TextSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Live Scene Switcher
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Live Scene Switcher",
                            style = MaterialTheme.typography.titleSmall,
                            color = TgkPalette.TextPrimary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.sceneState.scenes.take(4).forEach { scene ->
                                val active = scene.id == state.sceneState.activeSceneId
                                OutlinedButton(
                                    onClick = { viewModel.switchSceneLive(scene.id) },
                                    border = BorderStroke(
                                        1.dp,
                                        if (active) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                                    ),
                                ) {
                                    Text(
                                        text = scene.name.take(14),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Docked Unified Chat Panel (Official YouTube Live Chat & Meta Graph Live Comments)
            if (state.controls.showChatPanel) {
                item {
                    Surface(
                        color = TgkPalette.SurfacePanel,
                        border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Live Chat Panel",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TgkPalette.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                TextButton(onClick = { onNavigate(TgkRoute.Chat) }) {
                                    Text(TgkI18n.t("Full Chat Studio", "Poora Chat Studio"), color = TgkPalette.NeonCyan)
                                }
                            }
                            Text(
                                text = if (state.isStreamingLive) {
                                    "Listening for authorized YouTube Live Chat and Facebook Page comments on active broadcast."
                                } else {
                                    "Standby — Chat messages stream from official YouTube & Facebook APIs once broadcast goes live (zero synthetic messages)."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.TextSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}
