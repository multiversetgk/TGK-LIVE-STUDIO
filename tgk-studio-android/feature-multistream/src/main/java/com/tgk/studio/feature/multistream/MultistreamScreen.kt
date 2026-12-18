package com.tgk.studio.feature.multistream

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
            .background(TgkPalette.Background)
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
                Surface(
                    color = if (activeNotice.isError) TgkPalette.SurfaceElevated else TgkPalette.SurfacePanel,
                    border = BorderStroke(
                        1.dp,
                        if (activeNotice.isError) TgkPalette.SignalCritical else TgkPalette.NeonCyan,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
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
                            color = TgkPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::dismissNotice) {
                            Text(TgkI18n.t("Dismiss", "Band karo"), color = TgkPalette.NeonCyan)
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
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = TgkI18n.t("No Streaming Destinations Configured", "Koi streaming destination set nahi hai"),
                            style = MaterialTheme.typography.titleMedium,
                            color = TgkPalette.TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = TgkI18n.t("Add multiple YouTube channels, Facebook Live Pages, or custom RTMP/RTMPS servers. Compatible profiles share a single hardware MediaCodec pipeline automatically.", "Kai YouTube channel, Facebook Live Page ya custom RTMP/RTMPS server jodo. Compatible profiles ek hi hardware encoder share karte hain."),
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Dynamic Multi-Output Engine",
                    style = MaterialTheme.typography.titleLarge,
                    color = TgkPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (isMasterCaptureActive) {
                        "Master Capture Active · $activeOutputCount output(s) live"
                    } else {
                        "Single master capture · Shared packet fan-out for compatible profiles"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isMasterCaptureActive) TgkPalette.SignalNominal else TgkPalette.TextSecondary,
                )
            }

            Button(
                onClick = onAddDestination,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TgkPalette.NeonCyan,
                    contentColor = TgkPalette.OnNeonCyan,
                ),
            ) {
                Text(TgkI18n.t("Add Output", "Output jodo"))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onStartAllSelected,
                enabled = selectedCount > 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TgkPalette.ElectricBlue,
                    contentColor = TgkPalette.OnElectricBlue,
                ),
            ) {
                Text(TgkI18n.t("Start Selected ($selectedCount)", "Chune hue shuru karo ($selectedCount)"))
            }

            OutlinedButton(
                onClick = onAddDual,
                border = BorderStroke(1.dp, TgkPalette.NeonCyan),
            ) {
                Text(TgkI18n.t("Dual Live 16:9 + 9:16", "Dual Live 16:9 + 9:16"), color = TgkPalette.NeonCyan)
            }

            OutlinedButton(
                onClick = onAddLocalRecording,
                border = BorderStroke(1.dp, TgkPalette.ElectricBlue),
            ) {
                Text(TgkI18n.t("Local MP4 Record", "Phone me MP4 record"), color = TgkPalette.ElectricBlue)
            }

            OutlinedButton(
                onClick = onStopAll,
                enabled = activeOutputCount > 0 || isMasterCaptureActive,
                border = BorderStroke(1.dp, TgkPalette.SignalCritical),
            ) {
                Text(TgkI18n.t("Stop All", "Sab band karo"), color = TgkPalette.SignalCritical)
            }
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
    val capacityColor = when (capacity.capacityLevel) {
        DynamicCapacityLevel.OPTIMAL -> TgkPalette.SignalNominal
        DynamicCapacityLevel.MODERATE -> TgkPalette.NeonCyan
        DynamicCapacityLevel.HIGH_LOAD -> TgkPalette.SignalWarning
        DynamicCapacityLevel.OVERLOADED -> TgkPalette.SignalCritical
    }
    Surface(
        color = TgkPalette.SurfacePanel,
        border = BorderStroke(
            1.dp,
            if (capacity.overloadWarning != null || capacity.capacityLevel == DynamicCapacityLevel.OVERLOADED) {
                capacityColor
            } else {
                TgkPalette.BorderHairline
            },
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Dynamic Capacity · ${capacity.capacityLevel.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = capacityColor,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Thermal: ${capacity.thermalHeadroomPercent}% · Dropped: ${capacity.totalDroppedFrames}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (capacity.totalDroppedFrames > 0L) TgkPalette.SignalWarning else TgkPalette.TextSecondary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "HW Encoders: ${capacity.activeHardwareVideoEncoders} / ${capacity.maxHardwareVideoEncoders} (${capacity.encoderUtilizationPercent}%)",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (capacity.isHardwareEncoderLimitReached) TgkPalette.SignalWarning else TgkPalette.NeonCyan,
                )
                Text(
                    text = "Pipelines: $sharedPipelineCount",
                    style = MaterialTheme.typography.labelMedium,
                    color = TgkPalette.AccentPurple,
                )
                Text(
                    text = "Uplink: ${capacity.aggregateMeasuredBandwidthBps / 1000} / ${capacity.estimatedUploadBandwidthBps / 1000} kbps",
                    style = MaterialTheme.typography.labelMedium,
                    color = TgkPalette.TextSecondary,
                )
            }

            if (landscapeSceneId != null || portraitSceneId != null) {
                Text(
                    text = "Scenes · 16:9 ${landscapeSceneId ?: "Default"} · 9:16 ${portraitSceneId ?: "Default"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextSecondary,
                )
            }

            capacity.overloadWarning?.let { warning ->
                Text(
                    text = warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = capacityColor,
                )
            }
        }
    }
}

@Composable
private fun AdaptiveSuggestionCard(
    suggestion: AdaptiveQualitySuggestion,
    onApply: () -> Unit,
) {
    val borderColor = when (suggestion.severity) {
        SuggestionSeverity.CRITICAL -> TgkPalette.SignalCritical
        SuggestionSeverity.WARNING -> TgkPalette.SignalWarning
        SuggestionSeverity.INFO -> TgkPalette.AccentPurple
    }
    Surface(
        color = TgkPalette.SurfaceElevated,
        border = BorderStroke(1.dp, borderColor),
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Adaptive Quality · ${suggestion.reasonCode}",
                    style = MaterialTheme.typography.labelSmall,
                    color = borderColor,
                )
                Text(
                    text = suggestion.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextPrimary,
                )
            }
            if (suggestion.recommendedProfile != null && suggestion.targetOutputId != null) {
                TextButton(onClick = onApply) {
                    Text(TgkI18n.t("Apply", "Lagao"), color = TgkPalette.NeonCyan)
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
        OutputConnectionStatus.Idle -> "DISCONNECTED"
        is OutputConnectionStatus.Starting -> "STARTING"
        is OutputConnectionStatus.Connecting -> "CONNECTING (${status.attempt})"
        is OutputConnectionStatus.Live -> "LIVE"
        is OutputConnectionStatus.Reconnecting -> "RECONNECTING (${status.attempt}/${status.maxAttempts})"
        OutputConnectionStatus.Stopping -> "STOPPING"
        is OutputConnectionStatus.Failed -> "FAILED (${status.error.code})"
        is OutputConnectionStatus.Ended -> "ENDED"
    }

    val statusColor = when (status) {
        is OutputConnectionStatus.Live -> TgkPalette.SignalLive
        is OutputConnectionStatus.Connecting,
        is OutputConnectionStatus.Starting,
        is OutputConnectionStatus.Reconnecting -> TgkPalette.SignalWarning
        is OutputConnectionStatus.Failed -> TgkPalette.SignalCritical
        is OutputConnectionStatus.Ended -> TgkPalette.AccentPurple
        else -> TgkPalette.TextMuted
    }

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Checkbox(
                        checked = config.selectedForBatchStart,
                        onCheckedChange = onToggleSelect,
                    )
                    Column {
                        Text(
                            text = config.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TgkPalette.TextPrimary,
                        )
                        Text(
                            text = "${config.platform.name} (${config.accountOrPageId}) · ${config.profile.orientation.name} · " +
                                "${config.profile.resolution.width}x${config.profile.resolution.height} @ " +
                                "${config.profile.fps}fps · ${config.profile.videoBitrateBps / 1000} kbps",
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                    }
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (status is OutputConnectionStatus.Live) {
                val sinceLastPacketMs = System.currentTimeMillis() - telemetry.lastPacketAtEpochMs
                val (healthText, healthColor) = when {
                    telemetry.videoPacketsSent == 0L && telemetry.audioPacketsSent > 0L ->
                        TgkI18n.t("No video frames are going out (audio only). Check the camera/screen source.", "Video frames nahi ja rahe (sirf audio). Camera/screen source check karo.") to TgkPalette.SignalCritical
                    telemetry.lastPacketAtEpochMs > 0L && sinceLastPacketMs > 5_000L ->
                        TgkI18n.t("Data stalled (nothing sent for ${sinceLastPacketMs / 1000}s).", "Data ruk gaya (${sinceLastPacketMs / 1000}s se kuch nahi gaya).") to TgkPalette.SignalCritical
                    telemetry.videoPacketsSent > 0L && telemetry.currentBandwidthBps < 300_000L ->
                        TgkI18n.t("Video is going out but the bitrate is low (the scene may be static).", "Video ja raha hai par bitrate kam hai (scene static ho sakta hai).") to TgkPalette.SignalWarning
                    telemetry.videoPacketsSent > 0L ->
                        TgkI18n.t("Stream is running: the platform is receiving data.", "Stream chal rahi hai: platform ko data mil raha hai.") to TgkPalette.SignalNominal
                    else -> TgkI18n.t("Starting to send data…", "Data bhejna shuru ho raha hai…") to TgkPalette.TextSecondary
                }
                Text(
                    text = "Video: ${telemetry.videoPacketsSent} frames · Audio: ${telemetry.audioPacketsSent} · " +
                        "Sent: ${"%.1f".format(telemetry.totalBytesSent / 1_048_576.0)} MB",
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextSecondary,
                )
                Text(text = healthText, style = MaterialTheme.typography.labelMedium, color = healthColor)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = TgkI18n.t("Bandwidth: ${telemetry.currentBandwidthBps / 1000} kbps", "Bandwidth: ${telemetry.currentBandwidthBps / 1000} kbps"),
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextSecondary,
                )
                Text(
                    text = TgkI18n.t("Dropped: ${telemetry.droppedFrames} (${"%.1f".format(telemetry.dropRatePercent)}%)", "Gire frames: ${telemetry.droppedFrames} (${"%.1f".format(telemetry.dropRatePercent)}%)"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (telemetry.droppedFrames > 0) TgkPalette.SignalWarning else TgkPalette.TextSecondary,
                )
                Text(
                    text = if (sharedSubscriberCount > 1) {
                        "Shared Encoder ($sharedSubscriberCount outputs)"
                    } else {
                        telemetry.encoderName ?: "Standby"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (sharedSubscriberCount > 1) TgkPalette.NeonCyan else TgkPalette.TextMuted,
                )
            }

            if (status is OutputConnectionStatus.Failed) {
                Text(
                    text = status.error.userMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.SignalCritical,
                )
            } else if (status is OutputConnectionStatus.Ended) {
                Text(
                    text = "Broadcast ended (${status.reason}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextSecondary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (status) {
                    is OutputConnectionStatus.Live,
                    is OutputConnectionStatus.Connecting,
                    is OutputConnectionStatus.Reconnecting,
                    is OutputConnectionStatus.Starting -> {
                        OutlinedButton(onClick = onStop) {
                            Text(TgkI18n.t("Stop", "Band"), color = TgkPalette.SignalCritical)
                        }
                    }

                    is OutputConnectionStatus.Failed -> {
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TgkPalette.ElectricBlue,
                                contentColor = TgkPalette.OnElectricBlue,
                            ),
                        ) {
                            Text(TgkI18n.t("Retry", "Dobara try"))
                        }
                    }

                    else -> {
                        Button(
                            onClick = onStart,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TgkPalette.NeonCyan,
                                contentColor = TgkPalette.OnNeonCyan,
                            ),
                        ) {
                            Text(TgkI18n.t("Start", "Shuru"))
                        }
                    }
                }

                TextButton(onClick = onRemove) {
                    Text(TgkI18n.t("Remove", "Hatao"), color = TgkPalette.TextSecondary)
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
        dismissButton = { TextButton(onClick = onDismiss) { Text(TgkI18n.t("Cancel", "Nahi")) } },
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
        title = { Text(TgkI18n.t("Add Streaming Destination", "Naya stream destination jodo"), color = TgkPalette.TextPrimary) },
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
                    label = { Text(TgkI18n.t("Destination Name", "Destination ka naam")) },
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
                Text(TgkI18n.t("Save", "Save karo"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(TgkI18n.t("Cancel", "Nahi"), color = TgkPalette.TextSecondary)
            }
        },
    )
}
