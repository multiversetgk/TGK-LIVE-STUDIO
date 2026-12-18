package com.tgk.studio.feature.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.components.PrismBadge
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPillChip
import com.tgk.studio.core.ui.components.PrismToggleSwitch
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.audio.AudioBusDspConfig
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
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Mixer, 1 = Device Compatibility
    var showAdvanced by remember { mutableStateOf(false) }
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
            .background(Prism.ObsidianBg)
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
                        text = TgkI18n.t("Audio", "Awaaz"),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Prism.TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = TgkI18n.t("Output", "Output") + ": ${state.compatibility.activeOutputDeviceName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Prism.TextSecondary,
                        maxLines = 1,
                    )
                }
                PrismPillChip(
                    label = TgkI18n.t("Rescan", "Dobara scan"),
                    selected = false,
                    onClick = viewModel::refreshDevices,
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrismPillChip(
                    label = TgkI18n.t("Mixer", "Mixer"),
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                )
                PrismPillChip(
                    label = TgkI18n.t("Device check", "Device check"),
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                )
            }
        }

        state.clippingWarning?.let { clip ->
            item {
                PrismGlassCard(modifier = Modifier.fillMaxWidth(), isHighlighted = true) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = TgkI18n.t("Audio is clipping", "Awaaz phat rahi hai (clipping)"),
                            style = MaterialTheme.typography.titleSmall,
                            color = Prism.BroadcastCrimson,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(clip.message, style = MaterialTheme.typography.bodySmall, color = Prism.TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrismPillChip(
                                label = TgkI18n.t("Auto-trim -15%", "Auto kam karo -15%"),
                                selected = true,
                                onClick = { viewModel.autoTrimClippingBus(clip.busId) },
                            )
                            PrismPillChip(
                                label = TgkI18n.t("Dismiss", "Band karo"),
                                selected = false,
                                onClick = viewModel::dismissClippingWarning,
                            )
                        }
                    }
                }
            }
        }

        if (errorBanner != null || state.lastSystemNotice != null) {
            item {
                val msg = errorBanner ?: state.lastSystemNotice.orEmpty()
                val isErr = errorBanner != null
                PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErr) Prism.BroadcastCrimson else Prism.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        if (isErr) {
                            TextButton(onClick = viewModel::dismissError) {
                                Text(TgkI18n.t("Dismiss", "Band karo"), color = Prism.NeonLime)
                            }
                        }
                    }
                }
            }
        }

        if (activeTab == 1) {
            item { DeviceCompatibilityCard(state.compatibility, state.inputDevices.size) }
        } else {
            // Presets (quick) + optional profile / custom preset management
            item {
                PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(TgkI18n.t("Sound preset", "Sound preset"))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(BuiltInAudioPreset.entries) { preset ->
                                PrismPillChip(
                                    label = preset.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                                    selected = state.activeBuiltInPreset == preset,
                                    onClick = { viewModel.applyBuiltInPreset(preset) },
                                )
                            }
                        }

                        if (state.profiles.size > 1 || showAdvanced) {
                            SectionLabel(TgkI18n.t("Audio profile", "Audio profile"))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.profiles, key = { it.profileId }) { profile ->
                                    PrismPillChip(
                                        label = profile.name,
                                        selected = profile.profileId == state.activeProfileId,
                                        onClick = { viewModel.switchAudioProfile(profile.profileId) },
                                    )
                                }
                            }
                        }

                        if (state.savedPresets.isNotEmpty()) {
                            SectionLabel(TgkI18n.t("My presets", "Mere presets"))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.savedPresets, key = { it.presetId }) { saved ->
                                    PrismPillChip(
                                        label = saved.name,
                                        selected = false,
                                        onClick = { viewModel.loadSavedPreset(saved.presetId) },
                                    )
                                }
                            }
                        }

                        TextButton(onClick = { showAdvanced = !showAdvanced }) {
                            Text(
                                if (showAdvanced) TgkI18n.t("Hide save options", "Save options chhupao")
                                else TgkI18n.t("Save current as preset / profile", "Abhi ki setting preset / profile me save karo"),
                                color = Prism.TextSecondary,
                            )
                        }
                        if (showAdvanced) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = newPresetName,
                                    onValueChange = { newPresetName = it },
                                    label = { Text(TgkI18n.t("Preset name", "Preset ka naam")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                PrismPillChip(
                                    label = TgkI18n.t("Save", "Save"),
                                    selected = newPresetName.isNotBlank(),
                                    onClick = {
                                        if (newPresetName.isNotBlank()) {
                                            viewModel.saveCustomPreset(newPresetName)
                                            newPresetName = ""
                                        }
                                    },
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = newProfileName,
                                    onValueChange = { newProfileName = it },
                                    label = { Text(TgkI18n.t("New profile name", "Naye profile ka naam")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                PrismPillChip(
                                    label = TgkI18n.t("+ Profile", "+ Profile"),
                                    selected = newProfileName.isNotBlank(),
                                    onClick = {
                                        if (newProfileName.isNotBlank()) {
                                            viewModel.createAudioProfile(newProfileName)
                                            newProfileName = ""
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Input devices
            item {
                PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(TgkI18n.t("Microphone (${state.inputDevices.size})", "Microphone (${state.inputDevices.size})"))
                        state.inputDevices.forEach { dev ->
                            val selected = dev.deviceId == state.selectedMicDeviceId
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dev.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) Prism.NeonLime else Prism.TextPrimary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
                                    Text(
                                        text = if (dev.isConnected) TgkI18n.t("Connected", "Connected") else TgkI18n.t("Not connected", "Connected nahi"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (dev.isConnected) Prism.NeonMint else Prism.TextSecondary,
                                    )
                                    dev.limitationNote?.let { note ->
                                        Text(note, style = MaterialTheme.typography.labelSmall, color = Prism.TextSecondary)
                                    }
                                }
                                if (dev.category != AudioDeviceCategory.INTERNAL_DEVICE_AUDIO) {
                                    PrismPillChip(
                                        label = if (selected) TgkI18n.t("Active", "Chalu") else TgkI18n.t("Use", "Use karo"),
                                        selected = selected,
                                        onClick = { if (dev.isConnected && dev.isSupported) viewModel.selectMicrophone(dev.deviceId) },
                                    )
                                }
                            }
                        }
                        SectionLabel(TgkI18n.t("Audio source", "Audio source"))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AudioRoutingMode.entries) { mode ->
                                PrismPillChip(
                                    label = mode.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                                    selected = state.routingMode == mode,
                                    onClick = { viewModel.setRoutingMode(mode) },
                                )
                            }
                        }
                    }
                }
            }

            // Input channels (Mic, Game audio, External, Media)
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

            // Master output + global A/V sync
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
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = Prism.TextSecondary,
        fontWeight = FontWeight.Bold,
        letterSpacing = androidx.compose.ui.unit.TextUnit(0.8f, androidx.compose.ui.unit.TextUnitType.Sp),
    )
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
    onUpdateDsp: ((AudioBusDspConfig) -> AudioBusDspConfig) -> Unit,
) {
    var showEffects by remember { mutableStateOf(false) }
    val meterNormalized = ((bus.peakDbfs + 60f) / 60f).coerceIn(0f, 1f)
    val meterColor = when {
        bus.isClipping -> Prism.BroadcastCrimson
        meterNormalized > 0.85f -> Prism.SignalAmber
        else -> Prism.NeonLime
    }
    val sliderColors = SliderDefaults.colors(
        thumbColor = Prism.NeonLime,
        activeTrackColor = Prism.NeonLime,
        inactiveTrackColor = Color(0xFF2A2E3F),
    )

    PrismGlassCard(modifier = Modifier.fillMaxWidth(), isHighlighted = bus.isClipping) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isMaster) TgkI18n.t("Master", "Master") else bus.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (bus.isClipping) Prism.BroadcastCrimson else Prism.TextPrimary,
                        )
                        if (bus.isClipping) PrismBadge(text = "CLIP", dot = Prism.BroadcastCrimson)
                    }
                    Text(
                        text = if (bus.isAvailable) {
                            "${bus.volumePercent}%  ·  ${"%.0f".format(bus.peakDbfs)} dB"
                        } else {
                            bus.unavailableReason ?: TgkI18n.t("Unavailable", "Available nahi")
                        },
                        style = MaterialTheme.typography.labelSmall.merge(Prism.Tabular),
                        color = Prism.TextSecondary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PrismPillChip(
                        label = if (bus.isMuted) TgkI18n.t("Muted", "Mute") else "M",
                        selected = bus.isMuted,
                        onClick = onToggleMute,
                    )
                    if (!isMaster) {
                        PrismPillChip(label = "S", selected = bus.isSolo, onClick = onToggleSolo)
                    }
                    PrismPillChip(
                        label = "MON",
                        selected = bus.isMonitoring,
                        onClick = { if (canMonitor || bus.isMonitoring) onToggleMonitor() },
                    )
                }
            }

            LinearProgressIndicator(
                progress = { meterNormalized },
                color = meterColor,
                trackColor = Color(0xFF2A2E3F),
                modifier = Modifier.fillMaxWidth(),
            )

            Slider(
                value = bus.volumePercent.toFloat(),
                onValueChange = { onVolumeChange(it.toInt()) },
                valueRange = 0f..150f,
                colors = sliderColors,
            )

            TextButton(onClick = { showEffects = !showEffects }) {
                Text(
                    if (showEffects) TgkI18n.t("Hide effects", "Effects chhupao") else TgkI18n.t("Effects & sync", "Effects aur sync"),
                    color = Prism.TextSecondary,
                )
            }

            if (showEffects) {
                EffectRow(TgkI18n.t("Noise suppression", "Shor kam (Noise)"), bus.dsp.noiseSuppressionEnabled) { v ->
                    onUpdateDsp { it.copy(noiseSuppressionEnabled = v) }
                }
                EffectRow(TgkI18n.t("Noise gate", "Noise gate"), bus.dsp.noiseGateEnabled) { v ->
                    onUpdateDsp { it.copy(noiseGateEnabled = v) }
                }
                EffectRow(TgkI18n.t("Compressor", "Compressor"), bus.dsp.compressorEnabled) { v ->
                    onUpdateDsp { it.copy(compressorEnabled = v) }
                }
                EffectRow(TgkI18n.t("Equalizer", "Equalizer"), bus.dsp.eqEnabled) { v ->
                    onUpdateDsp { it.copy(eqEnabled = v) }
                }
                Spacer(Modifier.height(2.dp))
                SectionLabel(
                    if (isMaster) TgkI18n.t("Audio/video sync", "Audio/video sync")
                    else TgkI18n.t("Delay ${bus.delayMs} ms", "Delay ${bus.delayMs} ms"),
                )
                Slider(
                    value = bus.delayMs.toFloat(),
                    onValueChange = { onDelayChange(it.toInt()) },
                    valueRange = 0f..500f,
                    colors = sliderColors,
                )
            }
        }
    }
}

@Composable
private fun EffectRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Prism.TextPrimary)
        PrismToggleSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun DeviceCompatibilityCard(
    report: DeviceAudioCompatibilityReport,
    enumeratedCount: Int,
) {
    PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                TgkI18n.t("Does your phone support this?", "Aapka phone ye support karta hai?"),
                style = MaterialTheme.typography.titleMedium,
                color = Prism.TextPrimary,
            )
            Text(
                "Android API ${report.androidApiLevel} · $enumeratedCount audio inputs",
                style = MaterialTheme.typography.bodySmall,
                color = Prism.NeonLime,
            )
            CompatLine("Microphone permission", report.hasRecordAudioPermission, TgkI18n.t("Granted", "Mili hui"), TgkI18n.t("Missing", "Nahi mili"))
            CompatLine("Game / app audio capture", report.internalAudioPlaybackSupported, TgkI18n.t("Supported (Android 10+)", "Supported (Android 10+)"), TgkI18n.t("Not supported", "Support nahi"))
            CompatLine("USB audio", report.usbAudioSupported, TgkI18n.t("Supported", "Supported"), TgkI18n.t("Unavailable", "Available nahi"))
            Text("Bluetooth: ${report.bluetoothLimitationNote}", style = MaterialTheme.typography.bodySmall, color = Prism.TextSecondary)
            Text("Echo guard: ${report.feedbackLoopRiskNote}", style = MaterialTheme.typography.bodySmall, color = Prism.TextSecondary)
        }
    }
}

@Composable
private fun CompatLine(label: String, ok: Boolean, okText: String, badText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Prism.TextPrimary)
        PrismBadge(text = if (ok) okText else badText, dot = if (ok) Prism.NeonMint else Prism.SignalAmber)
    }
}
