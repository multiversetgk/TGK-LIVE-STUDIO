package com.tgk.studio.feature.audio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.audio.AudioBusState
import com.tgk.studio.domain.audio.AudioDeviceCategory
import com.tgk.studio.domain.audio.AudioRoutingMode
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.audio.BuiltInAudioPreset
import com.tgk.studio.domain.audio.DeviceAudioCompatibilityReport

@Composable
fun AudioStudioScreen(
    layoutMode: StudioLayoutMode,
    viewModel: AudioStudioViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Console & DSP, 1 = Device Compatibility
    var newPresetName by remember { mutableStateOf("") }
    var newProfileName by remember { mutableStateOf("") }

    val horizontalPadding = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 16.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 20.dp
        StudioLayoutMode.TABLET_PORTRAIT, StudioLayoutMode.TABLET_LANDSCAPE -> 28.dp
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(horizontal = horizontalPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Professional Audio Console",
                        style = MaterialTheme.typography.titleLarge,
                        color = TgkPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Focus: ${state.audioFocusStatus.name} · Output: ${state.compatibility.activeOutputDeviceName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )
                }
                OutlinedButton(onClick = viewModel::refreshDevices) {
                    Text("Rescan Devices", color = TgkPalette.NeonCyan)
                }
            }
        }

        // Mode Tabs: Mixer & DSP vs Real Device Compatibility Screen
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { activeTab = 0 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (activeTab == 0) TgkPalette.NeonCyan else TgkPalette.SurfacePanel,
                        contentColor = if (activeTab == 0) TgkPalette.OnNeonCyan else TgkPalette.TextSecondary,
                    ),
                ) {
                    Text("Audio Console")
                }
                Button(
                    onClick = { activeTab = 1 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (activeTab == 1) TgkPalette.ElectricBlue else TgkPalette.SurfacePanel,
                        contentColor = if (activeTab == 1) TgkPalette.OnElectricBlue else TgkPalette.TextSecondary,
                    ),
                ) {
                    Text("Device Compatibility")
                }
            }
        }

        // Automatic Clipping Warning Banner
        state.clippingWarning?.let { clip ->
            item {
                Surface(
                    color = TgkPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, TgkPalette.SignalCritical),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "AUTOMATIC CLIPPING WARNING",
                            style = MaterialTheme.typography.labelLarge,
                            color = TgkPalette.SignalCritical,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(clip.message, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.autoTrimClippingBus(clip.busId) },
                                colors = ButtonDefaults.buttonColors(containerColor = TgkPalette.SignalCritical),
                            ) { Text("Auto-Trim Gain (-15%)") }
                            OutlinedButton(onClick = viewModel::dismissClippingWarning) {
                                Text("Dismiss", color = TgkPalette.TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        if (errorBanner != null || state.lastSystemNotice != null) {
            item {
                val msg = errorBanner ?: state.lastSystemNotice.orEmpty()
                val isErr = errorBanner != null
                Surface(
                    color = TgkPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, if (isErr) TgkPalette.SignalCritical else TgkPalette.SignalWarning),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        if (isErr) {
                            TextButton(onClick = viewModel::dismissError) {
                                Text("Dismiss", color = TgkPalette.NeonCyan)
                            }
                        }
                    }
                }
            }
        }

        if (activeTab == 1) {
            item { DeviceCompatibilityCard(state.compatibility, state.inputDevices.size) }
        } else {
            // Audio Profiles + Built-in Presets (Voice Clarity, Gaming, Music) + Custom Presets
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.NeonCyan),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Audio Profiles", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.profiles, key = { it.profileId }) { profile ->
                                FilterChip(
                                    selected = profile.profileId == state.activeProfileId,
                                    onClick = { viewModel.switchAudioProfile(profile.profileId) },
                                    label = { Text(profile.name) },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newProfileName,
                                onValueChange = { newProfileName = it },
                                label = { Text("New Audio Profile") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(onClick = {
                                viewModel.createAudioProfile(newProfileName)
                                newProfileName = ""
                            }) { Text("+ Profile", color = TgkPalette.NeonCyan) }
                        }

                        Text("Studio DSP Presets", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(BuiltInAudioPreset.entries) { preset ->
                                FilterChip(
                                    selected = state.activeBuiltInPreset == preset,
                                    onClick = { viewModel.applyBuiltInPreset(preset) },
                                    label = { Text(preset.name.replace('_', ' ')) },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newPresetName,
                                onValueChange = { newPresetName = it },
                                label = { Text("Save Custom Preset") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    viewModel.saveCustomPreset(newPresetName)
                                    newPresetName = ""
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = TgkPalette.ElectricBlue),
                            ) { Text("Save") }
                        }
                        if (state.savedPresets.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(state.savedPresets, key = { it.presetId }) { saved ->
                                    OutlinedButton(onClick = { viewModel.loadSavedPreset(saved.presetId) }) {
                                        Text("Load: ${saved.name}", color = TgkPalette.AccentPurple)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Input Device Manager
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Input Device Manager (${state.inputDevices.size})", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                        state.inputDevices.forEach { dev ->
                            val selected = dev.deviceId == state.selectedMicDeviceId
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${dev.displayName} · ${if (dev.isConnected) "CONNECTED" else "DISCONNECTED"}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextPrimary,
                                    )
                                    dev.limitationNote?.let { note ->
                                        Text(note, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                                    }
                                }
                                if (dev.category != AudioDeviceCategory.INTERNAL_DEVICE_AUDIO) {
                                    OutlinedButton(
                                        enabled = dev.isConnected && dev.isSupported,
                                        onClick = { viewModel.selectMicrophone(dev.deviceId) },
                                    ) {
                                        Text(if (selected) "ACTIVE" else "Select", color = TgkPalette.NeonCyan)
                                    }
                                }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AudioRoutingMode.entries) { mode ->
                                FilterChip(
                                    selected = state.routingMode == mode,
                                    onClick = { viewModel.setRoutingMode(mode) },
                                    label = { Text(mode.name.replace('_', ' ')) },
                                )
                            }
                        }
                    }
                }
            }

            // 4 Independent Input Channels (Mic, Internal Gameplay, External Audio, Media Playback)
            items(state.inputBuses, key = { it.busId }) { bus ->
                AudioChannelCard(
                    bus = bus,
                    canMonitor = state.compatibility.isHeadphoneMonitoringSafe,
                    onVolumeChange = { viewModel.setBusVolume(bus.busId, it) },
                    onToggleMute = { viewModel.setBusMuted(bus.busId, !bus.isMuted) },
                    onToggleSolo = { viewModel.setBusSolo(bus.busId, !bus.isSolo) },
                    onToggleMonitor = { viewModel.setBusMonitoring(bus.busId, !bus.isMonitoring) },
                    onDelayChange = { viewModel.setBusDelayMs(bus.busId, it) },
                    onUpdateDsp = { transform -> viewModel.updateBusDsp(bus.busId, transform) },
                )
            }

            // Master Output Bus + Global A/V Sync
            item {
                AudioChannelCard(
                    bus = state.masterBus,
                    canMonitor = state.compatibility.isHeadphoneMonitoringSafe,
                    isMaster = true,
                    onVolumeChange = { viewModel.setBusVolume(AudioStudioState.BUS_MASTER, it) },
                    onToggleMute = { viewModel.setBusMuted(AudioStudioState.BUS_MASTER, !state.masterBus.isMuted) },
                    onToggleSolo = {},
                    onToggleMonitor = { viewModel.toggleMonitoring(!state.monitoringEnabled) },
                    onDelayChange = { viewModel.setAvSyncOffsetMs(it - 250) },
                    onUpdateDsp = { transform -> viewModel.updateBusDsp(AudioStudioState.BUS_MASTER, transform) },
                )
            }
        }
    }
}

@Composable
private fun AudioChannelCard(
    bus: AudioBusState,
    canMonitor: Boolean,
    isMaster: Boolean = false,
    onVolumeChange: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
    onToggleMonitor: () -> Unit,
    onDelayChange: (Int) -> Unit,
    onUpdateDsp: ((com.tgk.studio.domain.audio.AudioBusDspConfig) -> com.tgk.studio.domain.audio.AudioBusDspConfig) -> Unit,
) {
    val meterNormalized = ((bus.peakDbfs + 60f) / 60f).coerceIn(0f, 1f)
    Surface(
        color = TgkPalette.SurfacePanel,
        border = BorderStroke(
            1.dp,
            when {
                bus.isClipping -> TgkPalette.SignalCritical
                isMaster -> TgkPalette.ElectricBlue
                bus.isSolo -> TgkPalette.AccentPurple
                else -> TgkPalette.BorderHairline
            },
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${bus.label}${if (bus.isClipping) " [CLIP]" else ""}",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (bus.isClipping) TgkPalette.SignalCritical else TgkPalette.TextPrimary,
                    )
                    Text(
                        text = if (bus.isAvailable) {
                            "Fader ${bus.volumePercent}% · Peak ${"%.1f".format(bus.peakDbfs)} dBFS · Delay ${bus.delayMs}ms"
                        } else {
                            bus.unavailableReason ?: "Unavailable"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = onToggleMute) {
                        Text(if (bus.isMuted) "MUTED" else "M", color = if (bus.isMuted) TgkPalette.SignalCritical else TgkPalette.TextPrimary)
                    }
                    if (!isMaster) {
                        OutlinedButton(onClick = onToggleSolo) {
                            Text("S", color = if (bus.isSolo) TgkPalette.AccentPurple else TgkPalette.TextSecondary)
                        }
                    }
                    OutlinedButton(enabled = canMonitor || bus.isMonitoring, onClick = onToggleMonitor) {
                        Text(if (bus.isMonitoring) "MON ON" else "MON", color = TgkPalette.NeonCyan)
                    }
                }
            }

            LinearProgressIndicator(
                progress = { meterNormalized },
                color = if (bus.isClipping) TgkPalette.SignalCritical else TgkPalette.NeonCyan,
                trackColor = TgkPalette.SurfaceElevated,
                modifier = Modifier.fillMaxWidth(),
            )

            Slider(
                value = bus.volumePercent.toFloat(),
                onValueChange = { onVolumeChange(it.toInt()) },
                valueRange = 0f..150f,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("NS", style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary)
                Switch(
                    checked = bus.dsp.noiseSuppressionEnabled,
                    onCheckedChange = { v -> onUpdateDsp { it.copy(noiseSuppressionEnabled = v) } },
                )
                Text("Gate", style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary)
                Switch(
                    checked = bus.dsp.noiseGateEnabled,
                    onCheckedChange = { v -> onUpdateDsp { it.copy(noiseGateEnabled = v) } },
                )
                Text("Comp", style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary)
                Switch(
                    checked = bus.dsp.compressorEnabled,
                    onCheckedChange = { v -> onUpdateDsp { it.copy(compressorEnabled = v) } },
                )
                Text("EQ", style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary)
                Switch(
                    checked = bus.dsp.eqEnabled,
                    onCheckedChange = { v -> onUpdateDsp { it.copy(eqEnabled = v) } },
                )
            }

            Slider(
                value = bus.delayMs.toFloat(),
                onValueChange = { onDelayChange(it.toInt()) },
                valueRange = 0f..500f,
            )
        }
    }
}

@Composable
private fun DeviceCompatibilityCard(
    report: DeviceAudioCompatibilityReport,
    enumeratedCount: Int,
) {
    Surface(
        color = TgkPalette.SurfacePanel,
        border = BorderStroke(1.dp, TgkPalette.BorderHairline),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Real Device Audio Compatibility", style = MaterialTheme.typography.titleMedium, color = TgkPalette.TextPrimary)
            Text("Android API ${report.androidApiLevel} · $enumeratedCount audio inputs enumerated", style = MaterialTheme.typography.bodySmall, color = TgkPalette.NeonCyan)
            Text("RECORD_AUDIO: ${if (report.hasRecordAudioPermission) "Granted" else "Missing"}", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextPrimary)
            Text("Internal AudioPlaybackCapture: ${if (report.internalAudioPlaybackSupported) "Supported (API 29+)" else "Unsupported"}", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextPrimary)
            Text("USB Host Audio: ${if (report.usbAudioSupported) "Supported" else "Unavailable"}", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextPrimary)
            Text("Bluetooth SCO Policy: ${report.bluetoothLimitationNote}", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
            Text("Feedback Guard: ${report.feedbackLoopRiskNote}", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
        }
    }
}
