package com.tgk.studio.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import com.tgk.studio.domain.studio.BroadcastStreamingMode
import com.tgk.studio.domain.ux.StudioExperienceMode

@Composable
fun HomeDashboardScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var experienceMode by rememberSaveable { mutableStateOf(StudioExperienceMode.EASY) }
    var showDeviceDetails by rememberSaveable { mutableStateOf(false) }

    val horizontalPadding = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 16.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 20.dp
        StudioLayoutMode.TABLET_PORTRAIT, StudioLayoutMode.TABLET_LANDSCAPE -> 28.dp
    }

    val isPro = experienceMode == StudioExperienceMode.PRO

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(horizontal = horizontalPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Clean TGK Live Hero: Start Live, One-Tap Setup, Camera, Screen, My Studio
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(
                                        TgkPalette.ElectricBlue.copy(alpha = 0.18f),
                                        RoundedCornerShape(10.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "TGK",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TgkPalette.NeonCyan,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Column {
                                Text(
                                    text = "TGK STUDIO",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TgkPalette.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = experienceMode.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TgkPalette.TextSecondary,
                                )
                            }
                        }

                        // Easy / Pro mode toggle
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioExperienceMode.entries.forEach { mode ->
                                val selected = experienceMode == mode
                                OutlinedButton(
                                    onClick = {
                                        experienceMode = mode
                                        if (mode == StudioExperienceMode.PRO) {
                                            showDeviceDetails = true
                                        }
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                                    ),
                                    modifier = Modifier.height(34.dp),
                                ) {
                                    Text(
                                        text = if (mode == StudioExperienceMode.EASY) "Easy" else "Pro",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = if (isPro) {
                            "Manual bitrate, custom FPS, multi-platform streaming, and advanced audio controls."
                        } else {
                            "Pick Camera or Screen, choose your platform, and go live. Auto settings keep your video smooth."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                viewModel.prepareBroadcastMode(BroadcastStreamingMode.CAMERA)
                                onNavigate(TgkRoute.LivePreparation)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TgkPalette.ElectricBlue,
                                contentColor = TgkPalette.TextPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                        ) {
                            Text(
                                text = if (state.isLive) "Return Live" else "Start Live",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        if (!isPro) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.prepareBroadcastMode(BroadcastStreamingMode.CAMERA)
                                    onNavigate(TgkRoute.LiveStudio)
                                },
                                border = BorderStroke(1.dp, TgkPalette.NeonCyan.copy(alpha = 0.6f)),
                                modifier = Modifier.height(50.dp),
                            ) {
                                Text(
                                    text = "One-Tap",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TgkPalette.NeonCyan,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    // Familiar 3-card shortcut row: Camera | Screen | My Studio
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ModeShortcutButton(
                            title = "Camera",
                            accent = TgkPalette.NeonCyan,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                viewModel.prepareBroadcastMode(BroadcastStreamingMode.CAMERA)
                                onNavigate(TgkRoute.LivePreparation)
                            },
                        )
                        ModeShortcutButton(
                            title = "Screen",
                            accent = TgkPalette.ElectricBlue,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                viewModel.prepareBroadcastMode(BroadcastStreamingMode.SCREEN_GAME)
                                onNavigate(TgkRoute.LivePreparation)
                            },
                        )
                        ModeShortcutButton(
                            title = "My Studio",
                            accent = TgkPalette.AccentPurple,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(TgkRoute.StudioHub) },
                        )
                    }

                    // Expandable Device Readiness (keeps Home uncluttered in Easy Mode)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${state.activeMicName} · ${state.networkQualityLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TgkPalette.TextSecondary,
                            maxLines = 1,
                        )
                        TextButton(onClick = { showDeviceDetails = !showDeviceDetails }) {
                            Text(
                                text = if (showDeviceDetails) "Hide details" else "Device details",
                                color = TgkPalette.NeonCyan,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }

                    if (showDeviceDetails) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            TelemetryStatusRow(
                                label = "Microphone",
                                value = "${state.activeMicName} · ${if (state.micPermissionGranted) "${"%.0f".format(state.micRmsDbfs)} dBFS" else "Permission needed"}",
                                accent = TgkPalette.NeonCyan,
                            )
                            TelemetryStatusRow(
                                label = "Network",
                                value = state.networkQualityLabel,
                                accent = TgkPalette.ElectricBlue,
                            )
                            TelemetryStatusRow(
                                label = "Temperature",
                                value = state.deviceTemperatureLabel,
                                accent = if (state.thermalHeadroomPercent >= 70) TgkPalette.NeonCyan else TgkPalette.SignalWarning,
                            )
                        }
                    }
                }
            }
        }

        // 2. Connected Platforms
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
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
                        Text(
                            text = "Connected Platforms",
                            style = MaterialTheme.typography.titleMedium,
                            color = TgkPalette.TextPrimary,
                        )
                        TextButton(onClick = { onNavigate(TgkRoute.Multistream) }) {
                            Text("Manage", color = TgkPalette.NeonCyan)
                        }
                    }
                    DestinationSummaryRow(
                        label = "YouTube",
                        detail = if (state.youtubeDestinationCount > 0) "${state.youtubeDestinationCount} connected" else "Not connected",
                    )
                    DestinationSummaryRow(
                        label = "Facebook Live",
                        detail = if (state.facebookDestinationCount > 0) "${state.facebookDestinationCount} page(s)" else "Not connected",
                    )
                    DestinationSummaryRow(
                        label = "Custom RTMP",
                        detail = if (state.customRtmpDestinationCount > 0) "${state.customRtmpDestinationCount} saved" else "None added",
                    )
                }
            }
        }

        // 3. Ready-Made Scenes / My Scenes
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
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
                        Text(
                            text = if (isPro) "My Scenes (${state.savedScenes.size})" else "Ready-Made Scenes",
                            style = MaterialTheme.typography.titleMedium,
                            color = TgkPalette.TextPrimary,
                        )
                        TextButton(onClick = { onNavigate(TgkRoute.Scenes) }) {
                            Text("Customize", color = TgkPalette.NeonCyan)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.savedScenes.take(3).forEach { scene ->
                            val active = scene.id == state.activeSceneId
                            OutlinedButton(
                                onClick = {
                                    viewModel.selectSavedScene(scene.id)
                                    onNavigate(TgkRoute.LiveStudio)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (active) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = scene.name.take(14),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Recent Streams & Recording Library
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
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
                        Text(
                            text = "Recent Streams",
                            style = MaterialTheme.typography.titleMedium,
                            color = TgkPalette.TextPrimary,
                        )
                        TextButton(onClick = { onNavigate(TgkRoute.Recordings) }) {
                            Text("Recordings", color = TgkPalette.NeonCyan)
                        }
                    }
                    if (state.recentSessions.isEmpty()) {
                        Text(
                            text = "No recent streams yet. Tap Start Live to begin your first stream.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                    } else {
                        state.recentSessions.take(3).forEach { session ->
                            DestinationSummaryRow(
                                label = session.title,
                                detail = "${session.mode.displayName} · ${session.statusLabel}",
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    OutlinedButton(
                        onClick = { onNavigate(TgkRoute.Recordings) },
                        border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Open Recordings", color = TgkPalette.TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeShortcutButton(
    title: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier.height(48.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun TelemetryStatusRow(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TgkPalette.TextSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DestinationSummaryRow(
    label: String,
    detail: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TgkPalette.TextPrimary,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = TgkPalette.TextSecondary,
        )
    }
}
