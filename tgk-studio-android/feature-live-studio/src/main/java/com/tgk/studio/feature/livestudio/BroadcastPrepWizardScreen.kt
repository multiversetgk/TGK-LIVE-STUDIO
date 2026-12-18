package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.studio.BroadcastCategory
import com.tgk.studio.domain.studio.BroadcastEncoderChoice
import com.tgk.studio.domain.studio.BroadcastOrientationMode
import com.tgk.studio.domain.studio.BroadcastPrepStep
import com.tgk.studio.domain.studio.BroadcastPrivacy
import com.tgk.studio.domain.studio.BroadcastStreamingMode
import com.tgk.studio.domain.ux.EasyAutoRecommendationEngine
import com.tgk.studio.domain.ux.EasyStreamSetupStep
import com.tgk.studio.domain.ux.StudioExperienceMode

@Composable
fun BroadcastPrepWizardScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
    viewModel: BroadcastPrepViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val draft = state.draft
    var experienceMode by rememberSaveable { mutableStateOf(StudioExperienceMode.EASY) }
    val horizontalPadding = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp
    val totalSteps = if (experienceMode == StudioExperienceMode.EASY) {
        EasyStreamSetupStep.entries.size
    } else {
        7
    }
    val displayStepNumber = draft.currentStep.stepNumber.coerceAtMost(totalSteps)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(horizontal = horizontalPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Wizard Progress Header with Easy / Pro Switch & One-Tap Auto Quality
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "STEP $displayStepNumber OF $totalSteps · ${experienceMode.displayName.uppercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TgkPalette.NeonCyan,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = draft.currentStep.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = TgkPalette.TextPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    experienceMode = if (experienceMode == StudioExperienceMode.EASY) {
                                        StudioExperienceMode.PRO
                                    } else {
                                        StudioExperienceMode.EASY
                                    }
                                    if (experienceMode == StudioExperienceMode.EASY) {
                                        val autoRec = EasyAutoRecommendationEngine.recommendQuality(
                                            sourceMode = draft.streamingMode,
                                            estimatedUploadMbps = 10.0,
                                        )
                                        viewModel.updateVideoProfile(
                                            resolution = autoRec.resolution,
                                            fps = autoRec.fps,
                                            bitrateKbps = autoRec.bitrateKbps,
                                            encoder = autoRec.encoder,
                                        )
                                    }
                                },
                                border = BorderStroke(1.dp, TgkPalette.NeonCyan.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    text = if (experienceMode == StudioExperienceMode.EASY) "Easy" else "Pro",
                                    color = TgkPalette.NeonCyan,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            TextButton(onClick = { onNavigate(TgkRoute.LiveStudio) }) {
                                Text("Live Studio", color = TgkPalette.TextSecondary)
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { displayStepNumber / totalSteps.toFloat() },
                        color = TgkPalette.NeonCyan,
                        trackColor = TgkPalette.SurfaceSubtle,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Validation Error Banner
        draft.validationError?.let { error ->
            item {
                Surface(
                    color = TgkPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, TgkPalette.SignalWarning),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextPrimary,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        // Active Step Body
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (draft.currentStep) {
                        BroadcastPrepStep.STREAMING_MODE -> {
                            Text(
                                text = "Select how TGK STUDIO captures your master broadcast feed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.TextSecondary,
                            )
                            BroadcastStreamingMode.entries.forEach { mode ->
                                val unavailable = mode == BroadcastStreamingMode.EXTERNAL_VIDEO && !draft.externalVideoAvailable
                                val selected = draft.streamingMode == mode
                                Surface(
                                    color = if (selected) TgkPalette.ElectricBlue.copy(alpha = 0.16f) else TgkPalette.SurfaceSubtle,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                                    ),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mode.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = if (unavailable) TgkPalette.TextSecondary else TgkPalette.TextPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = if (unavailable) {
                                                    "Unavailable — No USB-C UVC / HDMI capture hardware detected"
                                                } else {
                                                    mode.subtitle
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (unavailable) TgkPalette.SignalWarning else TgkPalette.TextSecondary,
                                            )
                                        }
                                        OutlinedButton(onClick = { viewModel.selectStreamingMode(mode) }) {
                                            Text(
                                                text = if (unavailable) "Check" else if (selected) "Selected" else "Select",
                                                color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextPrimary,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        BroadcastPrepStep.DESTINATIONS -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Choose simultaneous streaming targets.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TgkPalette.TextSecondary,
                                )
                                TextButton(onClick = { onNavigate(TgkRoute.Multistream) }) {
                                    Text("Add Target", color = TgkPalette.NeonCyan)
                                }
                            }
                            if (state.multiOutput.destinations.isEmpty()) {
                                Text(
                                    text = "No YouTube, Facebook Page, or Custom RTMP destinations configured yet. You may continue to preview locally or add a destination in Multi-Stream.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TgkPalette.TextSecondary,
                                )
                            } else {
                                state.multiOutput.destinations.forEach { dest ->
                                    val checked = dest.id in draft.selectedDestinationIds
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(
                                                checked = checked,
                                                onCheckedChange = { viewModel.toggleDestination(dest.id) },
                                            )
                                            Column {
                                                Text(dest.displayName, color = TgkPalette.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                                Text(
                                                    "${dest.platform.name} · ${dest.profile.orientation.name}",
                                                    color = TgkPalette.TextSecondary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "Future platform adapters: Extensible PlatformAdapter slot ready for Twitch, Kick, and SRT modules.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TgkPalette.AccentPurple,
                            )
                        }

                        BroadcastPrepStep.ORIENTATION -> {
                            val maxEnc = state.multiOutput.capacity.maxHardwareVideoEncoders.coerceAtLeast(1)
                            Text(
                                text = "Device MediaCodec hardware encoder quota: $maxEnc simultaneous video pipeline(s).",
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.NeonCyan,
                            )
                            BroadcastOrientationMode.entries.forEach { mode ->
                                val selected = draft.orientationMode == mode
                                val supported = mode.requiredEncoderPipelines <= maxEnc
                                OutlinedButton(
                                    onClick = { viewModel.selectOrientationMode(mode) },
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = if (supported) mode.displayName else "${mode.displayName} (Requires 2 HW Encoders)",
                                        color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextPrimary,
                                    )
                                }
                            }
                        }

                        BroadcastPrepStep.VIDEO -> {
                            val presets = if (draft.orientationMode == BroadcastOrientationMode.PORTRAIT_9_16) {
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
                            Text("Resolution & Frame Rate", style = MaterialTheme.typography.labelMedium, color = TgkPalette.TextPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                presets.forEach { (res, label) ->
                                    OutlinedButton(
                                        onClick = { viewModel.updateVideoProfile(resolution = res) },
                                        border = BorderStroke(1.dp, if (draft.resolution == res) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                                    ) {
                                        Text(label, color = if (draft.resolution == res) TgkPalette.NeonCyan else TgkPalette.TextSecondary)
                                    }
                                }
                                listOf(30, 60).forEach { fps ->
                                    OutlinedButton(
                                        onClick = { viewModel.updateVideoProfile(fps = fps) },
                                        border = BorderStroke(1.dp, if (draft.fps == fps) TgkPalette.AccentPurple else TgkPalette.BorderHairline),
                                    ) {
                                        Text("${fps}fps", color = if (draft.fps == fps) TgkPalette.AccentPurple else TgkPalette.TextSecondary)
                                    }
                                }
                            }

                            Text("Target Bitrate: ${draft.bitrateKbps} kbps", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                            Slider(
                                value = draft.bitrateKbps.toFloat(),
                                onValueChange = { viewModel.updateVideoProfile(bitrateKbps = it.toInt()) },
                                valueRange = 1500f..12000f,
                            )

                            Text("Hardware Encoder", style = MaterialTheme.typography.labelMedium, color = TgkPalette.TextPrimary)
                            BroadcastEncoderChoice.entries.forEach { enc ->
                                OutlinedButton(
                                    onClick = { viewModel.updateVideoProfile(encoder = enc) },
                                    border = BorderStroke(1.dp, if (draft.encoderChoice == enc) TgkPalette.ElectricBlue else TgkPalette.BorderHairline),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(enc.label, color = if (draft.encoderChoice == enc) TgkPalette.NeonCyan else TgkPalette.TextPrimary)
                                }
                            }
                        }

                        BroadcastPrepStep.AUDIO -> {
                            AudioToggleRow(
                                label = "Microphone Input",
                                subtitle = if (state.audio.compatibility.hasRecordAudioPermission) "RECORD_AUDIO ready" else "Permission requested at broadcast start",
                                checked = draft.enableMicrophone,
                                onCheckedChange = { viewModel.updateAudioConfig(enableMicrophone = it) },
                            )
                            AudioToggleRow(
                                label = "Internal Device / Game Audio",
                                subtitle = "Android 10+ AudioPlaybackCapture (where app permits)",
                                checked = draft.enableInternalDeviceAudio,
                                onCheckedChange = { viewModel.updateAudioConfig(enableInternalDeviceAudio = it) },
                            )
                            AudioToggleRow(
                                label = "External Audio (USB-C / Interface / Wired)",
                                subtitle = "Automatic USB AudioManager routing when connected",
                                checked = draft.enableExternalAudio,
                                onCheckedChange = { viewModel.updateAudioConfig(enableExternalAudio = it) },
                            )
                            AudioToggleRow(
                                label = "Multi-Bus DSP Audio Mixing",
                                subtitle = "Noise Suppression, Gate, Compressor, 5-Band EQ & Limiter",
                                checked = draft.mixBusesActive,
                                onCheckedChange = { viewModel.updateAudioConfig(mixBusesActive = it) },
                            )
                            Text("Mic Bus Gain: ${draft.micGainPercent}%", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                            Slider(
                                value = draft.micGainPercent.toFloat(),
                                onValueChange = { viewModel.updateAudioConfig(micGainPercent = it.toInt()) },
                                valueRange = 0f..150f,
                            )
                        }

                        BroadcastPrepStep.METADATA -> {
                            OutlinedTextField(
                                value = draft.streamTitle,
                                onValueChange = { viewModel.updateMetadata(title = it) },
                                label = { Text(TgkI18n.t("Stream Title (optional, empty = TGK Live)", "Stream Title (optional, khali = TGK Live)")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = draft.streamDescription,
                                onValueChange = { viewModel.updateMetadata(description = it) },
                                label = { Text("Description (optional)") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text("Category (where platform API permits)", style = MaterialTheme.typography.labelMedium, color = TgkPalette.TextPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(BroadcastCategory.GAMING, BroadcastCategory.TECHNOLOGY, BroadcastCategory.MUSIC).forEach { cat ->
                                    OutlinedButton(
                                        onClick = { viewModel.updateMetadata(category = cat) },
                                        border = BorderStroke(1.dp, if (draft.category == cat) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                                    ) {
                                        Text(cat.label.take(10), color = if (draft.category == cat) TgkPalette.NeonCyan else TgkPalette.TextSecondary)
                                    }
                                }
                            }
                            Text("Privacy (where platform API permits)", style = MaterialTheme.typography.labelMedium, color = TgkPalette.TextPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BroadcastPrivacy.entries.forEach { priv ->
                                    OutlinedButton(
                                        onClick = { viewModel.updateMetadata(privacy = priv) },
                                        border = BorderStroke(1.dp, if (draft.privacy == priv) TgkPalette.ElectricBlue else TgkPalette.BorderHairline),
                                    ) {
                                        Text(priv.label, color = if (draft.privacy == priv) TgkPalette.NeonCyan else TgkPalette.TextSecondary)
                                    }
                                }
                            }
                            Text(
                                text = TgkI18n.t("Thumbnail: pick your own image with \"Choose thumbnail\" in the Go Live card on the Live screen (if you do not, YouTube picks a frame).", "Thumbnail: Live screen ke Go Live card me \"Thumbnail chuno\" se apni image lagao (nahi lagayi to YouTube khud frame chunega)."),
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.TextSecondary,
                            )
                        }

                        BroadcastPrepStep.PREVIEW_CONFIRM -> {
                            Text(
                                text = "Broadcast Pre-Flight Confirmation",
                                style = MaterialTheme.typography.titleMedium,
                                color = TgkPalette.NeonCyan,
                                fontWeight = FontWeight.Bold,
                            )
                            SummaryLine("Mode", draft.streamingMode.displayName)
                            SummaryLine("Orientation", draft.orientationMode.displayName)
                            SummaryLine("Video", "${draft.resolution.width}x${draft.resolution.height} @ ${draft.fps}fps · ${draft.bitrateKbps} kbps")
                            SummaryLine("Encoder", draft.encoderChoice.label)
                            SummaryLine("Title", draft.streamTitle.ifBlank { "TGK Live (default)" })
                            SummaryLine("Category / Privacy", "${draft.category.label} · ${draft.privacy.label}")
                            SummaryLine("Selected Targets", "${draft.selectedDestinationIds.size} destination(s)")
                        }
                    }
                }
            }
        }

        // Wizard Footer Back / Next / Enter Live Studio Navigation
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = viewModel::previousStep,
                    enabled = draft.currentStep.stepNumber > 1,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Text(TgkI18n.t("Back", "Peeche"), color = TgkPalette.TextPrimary)
                }

                if (draft.currentStep == BroadcastPrepStep.PREVIEW_CONFIRM) {
                    Button(
                        onClick = {
                            if (viewModel.confirmAndProceedToLiveStudio()) {
                                onNavigate(TgkRoute.LiveStudio)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TgkPalette.NeonCyan,
                            contentColor = TgkPalette.OnNeonCyan,
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(50.dp),
                    ) {
                        Text(TgkI18n.t("Enter Live Studio", "Live Studio kholo"), fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = { viewModel.nextStep() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TgkPalette.ElectricBlue,
                            contentColor = TgkPalette.TextPrimary,
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(50.dp),
                    ) {
                        Text(TgkI18n.t("Next Step", "Aage"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextPrimary, fontWeight = FontWeight.Medium)
    }
}
