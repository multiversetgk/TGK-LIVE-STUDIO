package com.tgk.studio.feature.livestudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.ui.components.PrismToggleSwitch
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.domain.audio.AudioStudioState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.streaming.VideoSourceKind

/**
 * First thing the LIVE tab shows (Prism style): a full-screen preview, the Screen / Camera mode pill and one big
 * "Ready" button. Everything else (channels, title, quality, ...) lives on the preparation page behind "Ready".
 */
@Composable
internal fun LiveLauncher(
    state: LiveStudioUiState,
    viewModel: LiveStudioViewModel,
    onReady: () -> Unit,
    onNavigate: (TgkRoute) -> Unit,
    onOpenSceneEditor: () -> Unit = {},
) {
    val source = state.controls.selectedVideoSource
    val isCamera = source != VideoSourceKind.SCREEN_CAPTURE
    val form by viewModel.liveForm.collectAsStateWithLifecycle()
    val focusOn by viewModel.focusMode.collectAsStateWithLifecycle()
    val focusNote by viewModel.focusNote.collectAsStateWithLifecycle()
    var showMenu by remember { mutableStateOf(false) }
    var showScreenSettings by remember { mutableStateOf(false) }

    // Camera mode shows the real camera right away; screen mode must not trigger the capture permission yet.
    // The LIVE tab is screen/game only (the camera pill was removed); a camera left over from an older version is switched back.
    LaunchedEffect(isCamera) {
        if (isCamera && !state.isStreamingLive) {
            viewModel.selectLauncherSource(VideoSourceKind.SCREEN_CAPTURE)
        }
    }
    // The first camera start usually opens the permission dialog and fails; when the user comes back from it
    // (or from any other app) the preview is started again, so the picture appears without extra taps.
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val latestCamera by androidx.compose.runtime.rememberUpdatedState(isCamera)
    val latestRunning by androidx.compose.runtime.rememberUpdatedState(state.isMasterRunning)
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        var retries = 0
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && latestCamera && !latestRunning && retries < 3) {
                retries++
                viewModel.startPreview()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (isCamera) {
            Box(
                modifier = Modifier
                    .fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                    ScenePreviewSurface(
                        previewId = "landscape",
                        controller = viewModel.previewController,
                        sceneRunning = state.isMasterRunning,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF121212)),
                contentAlignment = Alignment.Center,
            ) {
                val portrait = form.portraitOnly
                val ratioLabel = when {
                    form.portraitOnly -> "9:16"
                    form.alsoVertical -> "16:9 + 9:16"
                    else -> "16:9"
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.padding(bottom = 10.dp)) {
                        Box(
                            modifier = Modifier
                                .then(if (portrait) Modifier.height(170.dp).aspectRatio(9f / 16f) else Modifier.width(170.dp).aspectRatio(16f / 9f))
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0E1A33))
                                .border(2.dp, Color(0xFFE8E8E8), RoundedCornerShape(10.dp))
                                .clickable { showScreenSettings = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(ratioLabel, color = Color(0xFFCFD8F0), style = MaterialTheme.typography.bodyMedium)
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Prism.NeonLime)
                                .clickable { showScreenSettings = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = "Screen settings", tint = Color.Black, modifier = Modifier.size(14.dp))
                        }
                    }
                    Text(
                        TgkI18n.t("Output: $ratioLabel", "YouTube output: $ratioLabel"),
                        style = MaterialTheme.typography.labelMedium,
                        color = Prism.TextSecondary,
                    )
                    Text(
                        TgkI18n.t(
                            "Game capture: auto (${if (state.controls.gamePortrait) "Portrait" else "Landscape"})",
                            "Game capture: auto (${if (state.controls.gamePortrait) "Portrait" else "Landscape"})",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = Prism.TextSecondary,
                    )
                    val ramNow by viewModel.ramInfo.collectAsStateWithLifecycle()
                    val shizukuNow by viewModel.shizukuState.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) {
                        viewModel.refreshRam()
                        viewModel.refreshShizuku()
                    }
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ramNow?.let { r ->
                            val freeGb = String.format(java.util.Locale.US, "%.1f", r.freeMb / 1024.0)
                            val low = r.freeMb < 1800L
                            Text(
                                "RAM ${freeGb}G",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (low) Color(0xFFFF6B6B) else Prism.NeonLime,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFF1F232B))
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            if (shizukuNow == ShizukuCleaner.State.READY) "Shizuku ON" else "Shizuku OFF",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (shizukuNow == ShizukuCleaner.State.READY) Prism.NeonMint else Prism.TextSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF1F232B))
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                        val qLabel = "${minOf(state.controls.resolution.width, state.controls.resolution.height)}p${state.controls.fps}"
                        Text(
                            qLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF1F232B))
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                        if (form.lowLatency && !form.dvr) {
                            Text(
                                "ULTRA-LOW",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = Prism.PrismCyan,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Prism.PrismCyan.copy(alpha = 0.14f))
                                    .border(1.dp, Prism.PrismCyan.copy(alpha = 0.55f), RoundedCornerShape(50))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }

        // Top bar: menu, Indian creator brand pill, flip camera, profile
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RoundIconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Filled.MoreHoriz, contentDescription = "Settings", tint = Color.White)
                }
                if (isCamera) {
                    RoundIconButton(onClick = viewModel::flipCameraFacing) {
                        Icon(Icons.Filled.FlipCameraAndroid, contentDescription = "Flip camera", tint = Color.White)
                    }
                }
            }
            com.tgk.studio.core.ui.components.MadeInIndiaPill()
            RoundIconButton(onClick = { onNavigate(TgkRoute.Profile) }) {
                Icon(Icons.Filled.AccountCircle, contentDescription = "Profile", tint = Color.White)
            }
        }

        // Why preview/capture failed (permission denied, projection canceled, etc.) instead of a silent screen.
        LaunchedEffect(state.controls.statusNotice) {
            if (state.controls.statusNotice != null) {
                kotlinx.coroutines.delay(6_000)
                viewModel.dismissNotice()
            }
        }
        state.controls.statusNotice?.let { notice ->
            Text(
                notice,
                color = Color.White,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEE1C1C1C))
                    .border(1.dp, Prism.NeonLime.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .clickable(onClick = viewModel::dismissNotice)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }

        // Bottom: Screen | Camera pill + Ready
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!isCamera && !state.isStreamingLive) {
                if (state.isMasterRunning) {
                    Text(
                        TgkI18n.t(
                            "Preview is ON. Open your game and tap the eye in the floating TGK panel to see exactly what viewers will get.",
                            "Preview chalu hai. Game kholo aur floating TGK panel me eye dabao: viewers ko bilkul wahi dikhega.",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = Prism.NeonLime,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp),
                    )
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = { if (state.isMasterRunning) viewModel.stopPreview() else viewModel.startGamePreview() },
                    shape = RoundedCornerShape(50),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Prism.NeonLime),
                    modifier = Modifier.width(220.dp).height(44.dp),
                ) {
                    Text(
                        if (state.isMasterRunning) TgkI18n.t("Stop preview", "Preview band karo")
                        else TgkI18n.t("Preview before live", "Live se pehle preview"),
                        color = Prism.NeonLime,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onReady,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                modifier = Modifier
                    .width(220.dp)
                    .height(56.dp),
            ) {
                Text(
                    TgkI18n.t("Ready", "Ready"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    if (showScreenSettings) {
        ScreenSettingsSheet(
            state = state,
            landscape = !form.portraitOnly,
            portrait = form.portraitOnly || form.alsoVertical,
            onOutputs = viewModel::setLiveOutputs,
            onOrientation = viewModel::setGameOrientation,
            onSceneEditing = { showScreenSettings = false; onOpenSceneEditor() },
            onAudioMixer = { showScreenSettings = false; onNavigate(TgkRoute.Audio) },
            focusOn = focusOn,
            focusNote = focusNote,
            onFocus = viewModel::setFocusMode,
            onDismiss = { showScreenSettings = false },
        )
    }
    if (showMenu) {
        LauncherMenuSheet(
            state = state,
            isCamera = isCamera,
            viewModel = viewModel,
            onNavigate = { showMenu = false; onNavigate(it) },
            onSceneEdit = { showMenu = false; onOpenSceneEditor() },
            onDismiss = { showMenu = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SheetScaffold(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A1A1A),
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    TgkI18n.t("Close", "Band karo"),
                    style = MaterialTheme.typography.bodySmall,
                    color = Prism.TextSecondary,
                    modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
internal fun SheetRow(label: String, hint: String? = null, trailing: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = Color.White)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Prism.TextSecondary)
        }
        trailing()
    }
}

@Composable
internal fun NavRow(label: String, hint: String? = null, onClick: () -> Unit) {
    Box(modifier = Modifier.clickable(onClick = onClick)) {
        SheetRow(label, hint) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Prism.TextSecondary)
        }
    }
}

@Composable
private fun Segmented(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    Surface(shape = RoundedCornerShape(50), color = Color(0xFF2B2B2B)) {
        Row(modifier = Modifier.padding(3.dp)) {
            options.forEachIndexed { i, label ->
                val sel = i == selectedIndex
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) Color.White else Color.Transparent)
                        .clickable { onSelect(i) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        label,
                        color = if (sel) Color.Black else Color(0xFFBDBDBD),
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenSettingsSheet(
    state: LiveStudioUiState,
    landscape: Boolean,
    portrait: Boolean,
    onOutputs: (Boolean, Boolean) -> Unit,
    onOrientation: (Boolean) -> Unit,
    onSceneEditing: () -> Unit,
    onAudioMixer: () -> Unit,
    focusOn: Boolean,
    focusNote: String?,
    onFocus: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetScaffold(TgkI18n.t("Screen settings", "Screen settings"), onDismiss) {
        SheetRow(
            TgkI18n.t("Focus mode (save RAM)", "Focus mode (RAM bachao)"),
            TgkI18n.t(
                "Clears other apps from the background when preview/live starts. Only your game and TGK keep the RAM." +
                    (focusNote?.let { " $it" } ?: ""),
                "Preview/live shuru hote hi baaki apps background se hata deta hai. Sirf game aur TGK ke paas RAM rehti hai." +
                    (focusNote?.let { " $it" } ?: ""),
            ),
        ) {
            PrismToggleSwitch(checked = focusOn, onCheckedChange = onFocus)
        }
        SheetRow(
            TgkI18n.t("Broadcast aspect ratio", "Broadcast aspect ratio"),
            TgkI18n.t("'16:9 + 9:16' goes live in both at once", "'16:9 + 9:16' dono ek saath live jaate hain"),
        ) {
            val idx = if (landscape && portrait) 2 else if (portrait) 1 else 0
            Segmented(listOf("16:9", "9:16", "16:9 + 9:16"), idx) {
                when (it) {
                    0 -> onOutputs(true, false)
                    1 -> onOutputs(false, true)
                    else -> onOutputs(true, true)
                }
            }
        }
        SheetRow(
            TgkI18n.t("Capture orientation", "Capture orientation"),
            TgkI18n.t("How your game is held on the phone", "Game phone me kaise chalta hai"),
        ) {
            Segmented(
                listOf(TgkI18n.t("Landscape", "Landscape"), TgkI18n.t("Portrait", "Portrait")),
                if (state.controls.gamePortrait) 1 else 0,
            ) { onOrientation(it == 1) }
        }
        NavRow(TgkI18n.t("Scene editing", "Scene editing"), TgkI18n.t("Layers, overlays, game box", "Layers, overlays, game box"), onSceneEditing)
        NavRow(TgkI18n.t("Audio Mixer", "Audio Mixer"), TgkI18n.t("Mic, game audio, effects", "Mic, game audio, effects"), onAudioMixer)
    }
}

@Composable
private fun QuickTile(label: String, sub: String, icon: ImageVector, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(76.dp)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (on && enabled) Color.White else Color(0xFF333333)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = if (on && enabled) Color.Black else Color(0xFF9A9A9A))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (enabled) Color.White else Color(0xFF777777))
        Text(sub, style = MaterialTheme.typography.labelSmall, color = Prism.TextSecondary)
    }
}

@Composable
private fun LauncherMenuSheet(
    state: LiveStudioUiState,
    isCamera: Boolean,
    viewModel: LiveStudioViewModel,
    onNavigate: (TgkRoute) -> Unit,
    onSceneEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val mic = state.audio.inputBuses.firstOrNull { it.busId == AudioStudioState.BUS_MICROPHONE }
    val micOn = mic?.isMuted != true
    val noiseOn = mic?.dsp?.noiseSuppressionEnabled ?: true
    SheetScaffold(TgkI18n.t("Quick menu", "Quick menu"), onDismiss) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            QuickTile(
                TgkI18n.t("Flash", "Flash"),
                if (state.controls.torchOn) "on" else "off",
                if (state.controls.torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                on = state.controls.torchOn,
                enabled = isCamera,
                onClick = viewModel::toggleTorch,
            )
            QuickTile(
                TgkI18n.t("Mic", "Mic"),
                if (micOn) "on" else "off",
                if (micOn) Icons.Filled.Mic else Icons.Filled.MicOff,
                on = micOn,
                onClick = viewModel::toggleMicMute,
            )
            QuickTile(
                TgkI18n.t("Camera", "Camera"),
                if (state.controls.cameraEnabled) "on" else "off",
                if (state.controls.cameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                on = state.controls.cameraEnabled,
                enabled = isCamera,
                onClick = viewModel::toggleCameraEnabled,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(TgkI18n.t("Audio", "Audio"), style = MaterialTheme.typography.labelLarge, color = Prism.TextSecondary)
        SheetRow(TgkI18n.t("Noise suppressor", "Noise suppressor"), TgkI18n.t("Cuts fan / background noise from the mic", "Mic se background shor kam karta hai")) {
            PrismToggleSwitch(checked = noiseOn, onCheckedChange = viewModel::setNoiseSuppression)
        }
        NavRow(TgkI18n.t("Audio Mixer", "Audio Mixer")) { onNavigate(TgkRoute.Audio) }
        Spacer(Modifier.height(4.dp))
        Text(TgkI18n.t("Phone", "Phone"), style = MaterialTheme.typography.labelLarge, color = Prism.TextSecondary)
        val focusOn by viewModel.focusMode.collectAsStateWithLifecycle()
        val focusNote by viewModel.focusNote.collectAsStateWithLifecycle()
        SheetRow(
            TgkI18n.t("Focus mode (save RAM)", "Focus mode (RAM bachao)"),
            TgkI18n.t(
                "Clears other apps from the background when preview/live starts." + (focusNote?.let { " $it" } ?: ""),
                "Preview/live shuru hote hi baaki apps background se hata deta hai." + (focusNote?.let { " $it" } ?: ""),
            ),
        ) {
            PrismToggleSwitch(checked = focusOn, onCheckedChange = viewModel::setFocusMode)
        }
        Spacer(Modifier.height(4.dp))
        Text(TgkI18n.t("More", "More"), style = MaterialTheme.typography.labelLarge, color = Prism.TextSecondary)
        NavRow(TgkI18n.t("Scene editing", "Scene editing")) { onSceneEdit() }
        NavRow(TgkI18n.t("Live chat", "Live chat")) { onNavigate(TgkRoute.Chat) }
        NavRow(TgkI18n.t("Settings", "Settings")) { onNavigate(TgkRoute.Settings) }
    }
}

@Composable
private fun RoundIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color(0x66000000))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
