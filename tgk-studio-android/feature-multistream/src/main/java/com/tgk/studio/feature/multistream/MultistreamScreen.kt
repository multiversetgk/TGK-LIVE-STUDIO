package com.tgk.studio.feature.multistream

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.components.PrismBadge
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPillChip
import com.tgk.studio.core.ui.components.PrismPrimaryButton
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.multioutput.AdaptiveQualitySuggestion
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.DynamicCapacityLevel
import com.tgk.studio.domain.multioutput.HardwareCapacitySnapshot
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.multioutput.OutputTelemetrySnapshot
import com.tgk.studio.domain.multioutput.SuggestionSeverity

@Composable
fun MultistreamScreen(
    layoutMode: StudioLayoutMode,
    viewModel: MultistreamViewModel = hiltViewModel(),
) {
    val snapshot by viewModel.engineSnapshot.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var showDualDialog by remember { mutableStateOf(false) }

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
            MultistreamHeaderToolbar(
                isMasterCaptureActive = snapshot.isMasterCaptureActive,
                selectedCount = snapshot.destinations.count { it.selectedForBatchStart },
                activeOutputCount = snapshot.statuses.values.count { it is OutputConnectionStatus.Live },
                onAddDestination = { showAddDialog = true },
                onAddDual = { showDualDialog = true },
                onAddLocalRecording = viewModel::addLocalRecording,
                onStartAllSelected = viewModel::startAllSelected,
                onStopAll = viewModel::stopAllOutputs,
            )
        }

        if (notice != null) {
            item {
                val activeNotice = checkNotNull(notice)
                PrismGlassCard(modifier = Modifier.fillMaxWidth(), isHighlighted = !activeNotice.isError) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = activeNotice.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (activeNotice.isError) Prism.BroadcastCrimson else Prism.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::dismissNotice) {
                            Text(TgkI18n.t("Dismiss", "Band karo"), color = Prism.NeonLime)
                        }
                    }
                }
            }
        }

        item {
            HardwareCapacityBar(
                capacity = snapshot.capacity,
                sharedPipelineCount = snapshot.activePipelines.size,
                landscapeSceneId = snapshot.landscapeSceneId,
                portraitSceneId = snapshot.portraitSceneId,
            )
        }

        if (snapshot.suggestions.isNotEmpty()) {
            items(snapshot.suggestions, key = { it.id }) { suggestion ->
                AdaptiveSuggestionCard(
                    suggestion = suggestion,
                    onApply = { viewModel.applySuggestion(suggestion) },
                )
            }
        }

        if (snapshot.destinations.isEmpty()) {
            item {
                PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = TgkI18n.t("No outputs yet", "Abhi koi output nahi hai"),
                            style = MaterialTheme.typography.titleMedium,
                            color = Prism.TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = TgkI18n.t(
                                "Add YouTube, Facebook or any RTMP/RTMPS server. Compatible outputs share one hardware encoder automatically.",
                                "YouTube, Facebook ya koi bhi RTMP/RTMPS server jodo. Compatible outputs ek hi hardware encoder share karte hain.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = Prism.TextSecondary,
                        )
                    }
                }
            }
        } else {
            items(snapshot.destinations, key = { it.id }) { dest ->
                val status = snapshot.statuses[dest.id] ?: OutputConnectionStatus.Idle
                val telemetry = snapshot.telemetry[dest.id] ?: OutputTelemetrySnapshot(dest.id)
                val sharedSubscribers = snapshot.activePipelines
                    .firstOrNull { dest.id in it.subscriberOutputIds }
                    ?.subscriberOutputIds
                    ?.size ?: 0

                DestinationOutputCard(
                    config = dest,
                    status = status,
                    telemetry = telemetry,
                    sharedSubscriberCount = sharedSubscribers,
                    onToggleSelect = { selected -> viewModel.toggleBatchSelection(dest.id, selected) },
                    onStart = { viewModel.startOutput(dest.id) },
                    onStop = { viewModel.stopOutput(dest.id) },
                    onRetry = { viewModel.retryFailedOutput(dest.id) },
                    onRemove = { viewModel.removeDestination(dest.id) },
                )
            }
        }
    }

    if (showDualDialog) {
        DualLiveDialog(
            onDismiss = { showDualDialog = false },
            onConfirm = { name, url, horizontalKey, verticalKey ->
                viewModel.addDualLive(name, url, horizontalKey, verticalKey)
                showDualDialog = false
            },
        )
    }

    if (showAddDialog) {
        AddDestinationDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, platform, accountId, url, key, orientation, width, height, fps, bitrateKbps ->
                viewModel.addDestination(
                    displayName = name,
                    platform = platform,
                    accountOrPageId = accountId,
                    ingestUrl = url,
                    plainStreamKey = key,
                    orientation = orientation,
                    width = width,
                    height = height,
                    fps = fps,
                    videoBitrateKbps = bitrateKbps,
                )
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun MultistreamHeaderToolbar(
    isMasterCaptureActive: Boolean,
    selectedCount: Int,
    activeOutputCount: Int,
    onAddDestination: () -> Unit,
    onAddDual: () -> Unit,
    onAddLocalRecording: () -> Unit,
    onStartAllSelected: () -> Unit,
    onStopAll: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = TgkI18n.t("Multi-stream", "Multi-stream"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Prism.TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (isMasterCaptureActive) {
                        TgkI18n.t("Capture running · $activeOutputCount output(s) live", "Capture chal raha hai · $activeOutputCount output live")
                    } else {
                        TgkI18n.t("One capture, many platforms", "Ek capture, kai platforms")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isMasterCaptureActive) Prism.NeonMint else Prism.TextSecondary,
                )
            }
            if (activeOutputCount > 0) {
                PrismBadge(text = "LIVE $activeOutputCount", dot = Prism.BroadcastCrimson)
            }
        }

        PrismPrimaryButton(
            text = TgkI18n.t("+ Add output", "+ Output jodo"),
            onClick = onAddDestination,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrismPillChip(
                label = TgkI18n.t("Start selected ($selectedCount)", "Chune hue shuru ($selectedCount)"),
                selected = selectedCount > 0,
                onClick = { if (selectedCount > 0) onStartAllSelected() },
            )
            PrismPillChip(
                label = TgkI18n.t("Dual 16:9 + 9:16", "Dual 16:9 + 9:16"),
                selected = false,
                onClick = onAddDual,
            )
            PrismPillChip(
                label = TgkI18n.t("Record MP4", "MP4 record"),
                selected = false,
                onClick = onAddLocalRecording,
            )
            PrismPillChip(
                label = TgkI18n.t("Stop all", "Sab band"),
                selected = false,
                onClick = { if (activeOutputCount > 0 || isMasterCaptureActive) onStopAll() },
            )
        }
    }
}

@Composable
private fun HardwareCapacityBar(
    capacity: HardwareCapacitySnapshot,
    sharedPipelineCount: Int,
    landscapeSceneId: String?,
    portraitSceneId: String?,
) {
    var showDetails by remember { mutableStateOf(false) }
    val capacityColor = when (capacity.capacityLevel) {
        DynamicCapacityLevel.OPTIMAL -> Prism.NeonMint
        DynamicCapacityLevel.MODERATE -> Prism.NeonLime
        DynamicCapacityLevel.HIGH_LOAD -> Prism.SignalAmber
        DynamicCapacityLevel.OVERLOADED -> Prism.BroadcastCrimson
    }
    val capacityLabel = when (capacity.capacityLevel) {
        DynamicCapacityLevel.OPTIMAL -> TgkI18n.t("PHONE LOAD · OK", "PHONE LOAD · THEEK")
        DynamicCapacityLevel.MODERATE -> TgkI18n.t("PHONE LOAD · MEDIUM", "PHONE LOAD · MEDIUM")
        DynamicCapacityLevel.HIGH_LOAD -> TgkI18n.t("PHONE LOAD · HIGH", "PHONE LOAD · ZYADA")
        DynamicCapacityLevel.OVERLOADED -> TgkI18n.t("PHONE LOAD · OVERLOAD", "PHONE LOAD · OVERLOAD")
    }
    PrismGlassCard(
        modifier = Modifier.fillMaxWidth(),
        isHighlighted = capacity.overloadWarning != null || capacity.capacityLevel == DynamicCapacityLevel.OVERLOADED,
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
                PrismBadge(text = capacityLabel, dot = capacityColor)
                TextButton(onClick = { showDetails = !showDetails }) {
                    Text(
                        if (showDetails) TgkI18n.t("Hide", "Chhupao") else TgkI18n.t("Details", "Details"),
                        color = Prism.TextSecondary,
                    )
                }
            }

            Text(
                text = "HW encoders ${capacity.activeHardwareVideoEncoders}/${capacity.maxHardwareVideoEncoders}  ·  " +
                    "Uplink ${capacity.aggregateMeasuredBandwidthBps / 1000}/${capacity.estimatedUploadBandwidthBps / 1000} kbps",
                style = MaterialTheme.typography.bodySmall.merge(Prism.Tabular),
                color = if (capacity.isHardwareEncoderLimitReached) Prism.SignalAmber else Prism.TextPrimary,
            )

            capacity.overloadWarning?.let { warning ->
                Text(text = warning, style = MaterialTheme.typography.bodySmall, color = capacityColor)
            }

            if (showDetails) {
                Text(
                    text = "Thermal ${capacity.thermalHeadroomPercent}%  ·  Dropped ${capacity.totalDroppedFrames}  ·  " +
                        "Pipelines $sharedPipelineCount  ·  Encoder ${capacity.encoderUtilizationPercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (capacity.totalDroppedFrames > 0L) Prism.SignalAmber else Prism.TextSecondary,
                )
                if (landscapeSceneId != null || portraitSceneId != null) {
                    Text(
                        text = "Scenes · 16:9 ${landscapeSceneId ?: "Default"} · 9:16 ${portraitSceneId ?: "Default"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Prism.TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AdaptiveSuggestionCard(
    suggestion: AdaptiveQualitySuggestion,
    onApply: () -> Unit,
) {
    val accent = when (suggestion.severity) {
        SuggestionSeverity.CRITICAL -> Prism.BroadcastCrimson
        SuggestionSeverity.WARNING -> Prism.SignalAmber
        SuggestionSeverity.INFO -> Prism.PrismViolet
    }
    PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = TgkI18n.t("Quality tip", "Quality tip"),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = suggestion.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = Prism.TextPrimary,
                )
            }
            if (suggestion.recommendedProfile != null && suggestion.targetOutputId != null) {
                TextButton(onClick = onApply) {
                    Text(TgkI18n.t("Apply", "Lagao"), color = Prism.NeonLime, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DestinationOutputCard(
    config: OutputDestinationConfig,
    status: OutputConnectionStatus,
    telemetry: OutputTelemetrySnapshot,
    sharedSubscriberCount: Int,
    onToggleSelect: (Boolean) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
) {
    val statusLabel = when (status) {
        OutputConnectionStatus.Idle -> TgkI18n.t("READY", "READY")
        is OutputConnectionStatus.Starting -> "STARTING"
        is OutputConnectionStatus.Connecting -> "CONNECTING (${status.attempt})"
        is OutputConnectionStatus.Live -> "LIVE"
        is OutputConnectionStatus.Reconnecting -> "RECONNECTING (${status.attempt}/${status.maxAttempts})"
        OutputConnectionStatus.Stopping -> "STOPPING"
        is OutputConnectionStatus.Failed -> "FAILED (${status.error.code})"
        is OutputConnectionStatus.Ended -> "ENDED"
    }

    val statusColor = when (status) {
        is OutputConnectionStatus.Live -> Prism.BroadcastCrimson
        is OutputConnectionStatus.Connecting,
        is OutputConnectionStatus.Starting,
        is OutputConnectionStatus.Reconnecting -> Prism.SignalAmber
        is OutputConnectionStatus.Failed -> Prism.BroadcastCrimson
        is OutputConnectionStatus.Ended -> Prism.PrismViolet
        else -> Prism.TextSecondary
    }
    val pillShape = RoundedCornerShape(50)

    PrismGlassCard(
        modifier = Modifier.fillMaxWidth(),
        isHighlighted = status is OutputConnectionStatus.Live,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Checkbox(
                        checked = config.selectedForBatchStart,
                        onCheckedChange = onToggleSelect,
                        colors = CheckboxDefaults.colors(
                            checkedColor = Prism.NeonLime,
                            checkmarkColor = Prism.ObsidianBg,
                            uncheckedColor = Prism.TextSecondary,
                        ),
                    )
                    Column {
                        Text(
                            text = config.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Prism.TextPrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = "${config.platform.name} · ${config.profile.orientation.name} · " +
                                "${config.profile.resolution.width}x${config.profile.resolution.height} · " +
                                "${config.profile.fps}fps · ${config.profile.videoBitrateBps / 1000} kbps",
                            style = MaterialTheme.typography.labelSmall.merge(Prism.Tabular),
                            color = Prism.TextSecondary,
                        )
                    }
                }
                PrismBadge(text = statusLabel, dot = statusColor)
            }

            if (status is OutputConnectionStatus.Live) {
                val sinceLastPacketMs = System.currentTimeMillis() - telemetry.lastPacketAtEpochMs
                val (healthText, healthColor) = when {
                    telemetry.videoPacketsSent == 0L && telemetry.audioPacketsSent > 0L ->
                        TgkI18n.t("No video frames are going out (audio only). Check the camera/screen source.", "Video frames nahi ja rahe (sirf audio). Camera/screen source check karo.") to Prism.BroadcastCrimson
                    telemetry.lastPacketAtEpochMs > 0L && sinceLastPacketMs > 5_000L ->
                        TgkI18n.t("Data stalled (nothing sent for ${sinceLastPacketMs / 1000}s).", "Data ruk gaya (${sinceLastPacketMs / 1000}s se kuch nahi gaya).") to Prism.BroadcastCrimson
                    telemetry.videoPacketsSent > 0L && telemetry.currentBandwidthBps < 300_000L ->
                        TgkI18n.t("Video is going out but the bitrate is low (the scene may be static).", "Video ja raha hai par bitrate kam hai (scene static ho sakta hai).") to Prism.SignalAmber
                    telemetry.videoPacketsSent > 0L ->
                        TgkI18n.t("Stream is running: the platform is receiving data.", "Stream chal rahi hai: platform ko data mil raha hai.") to Prism.NeonMint
                    else -> TgkI18n.t("Starting to send data…", "Data bhejna shuru ho raha hai…") to Prism.TextSecondary
                }
                Text(text = healthText, style = MaterialTheme.typography.labelMedium, color = healthColor)
            }

            if (status is OutputConnectionStatus.Live || telemetry.droppedFrames > 0 || sharedSubscriberCount > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${telemetry.currentBandwidthBps / 1000} kbps",
                        style = MaterialTheme.typography.bodySmall.merge(Prism.Tabular),
                        color = Prism.TextPrimary,
                    )
                    Text(
                        text = TgkI18n.t(
                            "Dropped ${telemetry.droppedFrames} (${"%.1f".format(telemetry.dropRatePercent)}%)",
                            "Gire frames ${telemetry.droppedFrames} (${"%.1f".format(telemetry.dropRatePercent)}%)",
                        ),
                        style = MaterialTheme.typography.bodySmall.merge(Prism.Tabular),
                        color = if (telemetry.droppedFrames > 0) Prism.SignalAmber else Prism.TextSecondary,
                    )
                    Text(
                        text = if (sharedSubscriberCount > 1) {
                            "Shared encoder ×$sharedSubscriberCount"
                        } else {
                            telemetry.encoderName ?: "Standby"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (sharedSubscriberCount > 1) Prism.NeonLime else Prism.TextSecondary,
                    )
                }
            }

            if (status is OutputConnectionStatus.Failed) {
                Text(
                    text = status.error.userMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = Prism.BroadcastCrimson,
                )
            } else if (status is OutputConnectionStatus.Ended) {
                Text(
                    text = "Broadcast ended (${status.reason}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = Prism.TextSecondary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (status) {
                    is OutputConnectionStatus.Live,
                    is OutputConnectionStatus.Connecting,
                    is OutputConnectionStatus.Reconnecting,
                    is OutputConnectionStatus.Starting -> {
                        OutlinedButton(
                            onClick = onStop,
                            shape = pillShape,
                            border = BorderStroke(1.dp, Prism.BroadcastCrimson),
                        ) {
                            Text(TgkI18n.t("Stop", "Band"), color = Prism.BroadcastCrimson, fontWeight = FontWeight.Bold)
                        }
                    }

                    is OutputConnectionStatus.Failed -> {
                        Button(
                            onClick = onRetry,
                            shape = pillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Prism.NeonLime,
                                contentColor = Prism.ObsidianBg,
                            ),
                        ) {
                            Text(TgkI18n.t("Retry", "Dobara try"), fontWeight = FontWeight.Bold)
                        }
                    }

                    else -> {
                        Button(
                            onClick = onStart,
                            shape = pillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Prism.NeonLime,
                                contentColor = Prism.ObsidianBg,
                            ),
                        ) {
                            Text(TgkI18n.t("Start", "Shuru"), fontWeight = FontWeight.Bold)
                        }
                    }
                }

                TextButton(onClick = onRemove) {
                    Text(TgkI18n.t("Remove", "Hatao"), color = Prism.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun DualLiveDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, ingestUrl: String, horizontalKey: String, verticalKey: String) -> Unit,
) {
    var name by remember { mutableStateOf("YouTube") }
    var ingestUrl by remember { mutableStateOf("rtmps://a.rtmps.youtube.com:443/live2") }
    var horizontalKey by remember { mutableStateOf("") }
    var verticalKey by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TgkPalette.SurfacePanel,
        title = { Text("Dual Live: Horizontal + Vertical", color = TgkPalette.TextPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Ek hi scene do size me ek saath live: 16:9 (1280x720) aur 9:16 (720x1280). " +
                        TgkI18n.t("Create two separate lives in YouTube Studio (one horizontal, one vertical) and enter both Stream Keys here.", "YouTube Studio me do alag live banao (ek horizontal, ek vertical) aur dono ki Stream Key yahan daalo."),
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextSecondary,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(TgkI18n.t("Name", "Naam")) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = ingestUrl,
                    onValueChange = { ingestUrl = it },
                    label = { Text(TgkI18n.t("Server URL", "Server URL")) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = horizontalKey,
                    onValueChange = { horizontalKey = it },
                    label = { Text("Horizontal (16:9) Stream Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                OutlinedTextField(
                    value = verticalKey,
                    onValueChange = { verticalKey = it },
                    label = { Text("Vertical (9:16) Stream Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                Text(
                    TgkI18n.t("Both outputs are encoded together, so the phone works harder. ", "Dono outputs ek saath encode hote hain, isliye phone par load zyada hota hai. ") +
                        TgkI18n.t("If it gets hot, lower the bitrate.", "Garam ho to bitrate kam karo."),
                    style = MaterialTheme.typography.labelSmall,
                    color = TgkPalette.SignalWarning,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, ingestUrl, horizontalKey, verticalKey) },
                enabled = horizontalKey.isNotBlank() && verticalKey.isNotBlank() && ingestUrl.isNotBlank(),
            ) { Text("Add Both") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private data class RtmpPreset(val label: String, val ingestUrl: String)

private val RTMP_PRESETS = listOf(
    RtmpPreset("Twitch", "rtmps://ingest.global-contribute.live-video.net:443/app"),
    RtmpPreset("TikTok", "rtmp://"),
    RtmpPreset("Kick", "rtmps://"),
    RtmpPreset("Insta", "rtmps://"),
)

@Composable
private fun AddDestinationDialog(
    onDismiss: () -> Unit,
    onConfirm: (
        displayName: String,
        platform: DestinationPlatform,
        accountOrPageId: String,
        ingestUrl: String,
        plainStreamKey: String,
        orientation: OutputOrientation,
        width: Int,
        height: Int,
        fps: Int,
        videoBitrateKbps: Int,
    ) -> Unit,
) {
    var displayName by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf(DestinationPlatform.YOUTUBE) }
    var accountId by remember { mutableStateOf("") }
    var ingestUrl by remember { mutableStateOf("rtmps://a.rtmps.youtube.com:443/live2") }
    var streamKey by remember { mutableStateOf("") }
    var orientation by remember { mutableStateOf(OutputOrientation.LANDSCAPE_16_9) }
    var widthText by remember { mutableStateOf("1280") }
    var heightText by remember { mutableStateOf("720") }
    var fpsText by remember { mutableStateOf("30") }
    var bitrateKbpsText by remember { mutableStateOf("4500") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TgkPalette.SurfacePanel,
        title = { Text("Add Streaming Destination", color = TgkPalette.TextPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DestinationPlatform.entries.forEach { candidate ->
                        OutlinedButton(
                            onClick = {
                                platform = candidate
                                ingestUrl = when (candidate) {
                                    DestinationPlatform.YOUTUBE -> "rtmps://a.rtmps.youtube.com:443/live2"
                                    DestinationPlatform.FACEBOOK_LIVE -> "rtmps://live-api-s.facebook.com:443/rtmp"
                                    DestinationPlatform.CUSTOM_RTMP -> "rtmps://ingest.example.com:443/live"
                                    DestinationPlatform.CUSTOM_ADAPTER -> "rtmps://ingest.partner.example:443/app"
                                }
                            },
                            border = BorderStroke(
                                1.dp,
                                if (platform == candidate) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                            ),
                        ) {
                            Text(
                                text = when (candidate) {
                                    DestinationPlatform.YOUTUBE -> "YouTube"
                                    DestinationPlatform.FACEBOOK_LIVE -> "Facebook"
                                    DestinationPlatform.CUSTOM_RTMP -> "RTMP"
                                    DestinationPlatform.CUSTOM_ADAPTER -> "Adapter"
                                },
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                // One-tap presets for popular RTMP services. They are plain custom-RTMP outputs, so any
                // service that gives you a server URL + stream key works the same way.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RTMP_PRESETS.forEach { preset ->
                        OutlinedButton(
                            onClick = {
                                platform = DestinationPlatform.CUSTOM_RTMP
                                ingestUrl = preset.ingestUrl
                                if (displayName.isBlank()) displayName = preset.label
                            },
                            border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                        ) {
                            Text(preset.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Text(
                    text = TgkI18n.t("Twitch / TikTok / Kick / Instagram: copy the Server URL and Stream Key from your dashboard and paste them here.", "Twitch / TikTok / Kick / Instagram: apne dashboard se Server URL aur Stream Key copy karke yahan paste karo."),
                    style = MaterialTheme.typography.labelSmall,
                    color = TgkPalette.TextSecondary,
                )

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Destination Name") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = accountId,
                    onValueChange = { accountId = it },
                    label = { Text("Channel / Page ID") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = ingestUrl,
                    onValueChange = { ingestUrl = it },
                    label = { Text("Ingest URL (rtmp:// or rtmps://)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = streamKey,
                    onValueChange = { streamKey = it },
                    label = { Text("Stream Key (Encrypted in Android Keystore)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutputOrientation.entries.forEach { orient ->
                        OutlinedButton(
                            onClick = {
                                orientation = orient
                                val preset = OutputResolution.defaultFor(orient)
                                widthText = preset.width.toString()
                                heightText = preset.height.toString()
                            },
                            border = BorderStroke(
                                1.dp,
                                if (orientation == orient) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                            ),
                        ) {
                            Text(
                                text = when (orient) {
                                    OutputOrientation.LANDSCAPE_16_9 -> "16:9"
                                    OutputOrientation.PORTRAIT_9_16 -> "9:16"
                                    OutputOrientation.CUSTOM -> "Custom"
                                },
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { widthText = it.filter(Char::isDigit) },
                        label = { Text("Width") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it.filter(Char::isDigit) },
                        label = { Text("Height") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fpsText,
                        onValueChange = { fpsText = it.filter(Char::isDigit) },
                        label = { Text("FPS") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = bitrateKbpsText,
                        onValueChange = { bitrateKbpsText = it.filter(Char::isDigit) },
                        label = { Text("Bitrate (kbps)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        displayName.ifBlank { "${platform.name} Output" },
                        platform,
                        accountId.ifBlank { "default-account" },
                        ingestUrl,
                        streamKey,
                        orientation,
                        widthText.toIntOrNull() ?: 1280,
                        heightText.toIntOrNull() ?: 720,
                        fpsText.toIntOrNull() ?: 30,
                        bitrateKbpsText.toIntOrNull() ?: 4500,
                    )
                },
                enabled = ingestUrl.isNotBlank() && streamKey.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TgkPalette.TextSecondary)
            }
        },
    )
}
