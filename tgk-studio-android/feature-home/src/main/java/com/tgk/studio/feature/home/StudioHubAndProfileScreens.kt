package com.tgk.studio.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkPalette

/**
 * Primary STUDIO tab hub providing organized access to every TGK STUDIO production workspace:
 * Scene Editor, Overlay Editor, Audio Studio, Video Studio, Multi-Stream Manager, Chat Studio, and Live Console.
 */
@Composable
fun StudioHubScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val horizontalPadding = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp

    val tools = listOf(
        Triple("Live Studio Console", "Master preview, scene switching, audio mixer, chat & recording", TgkRoute.LiveStudio),
        Triple("Scene Editor", "${state.savedScenes.size} scene(s) configured · Camera, Screen, Graphics", TgkRoute.Scenes),
        Triple("Overlay Editor", "PNG, animated GIF, text overlays, transitions & z-order", TgkRoute.Overlays),
        Triple("Audio Studio", "${state.activeMicName} · 5-Band EQ, Gate, Compressor & Limiter", TgkRoute.Audio),
        Triple("Video Studio", "CameraX optics, MediaCodec H.264/H.265 & GOP tuning", TgkRoute.Video),
        Triple("Multi-Stream Outputs", "YouTube, Facebook Live Pages & Custom RTMP destinations", TgkRoute.Multistream),
        Triple("Unified Chat Studio", "Official YouTube Live Chat & Meta Graph Live Comments", TgkRoute.Chat),
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(horizontal = horizontalPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "STUDIO WORKSPACES",
                    style = MaterialTheme.typography.labelMedium,
                    color = TgkPalette.NeonCyan,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Production & Broadcast Tools",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TgkPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        tools.forEach { (title, subtitle, route) ->
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                color = TgkPalette.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.TextSecondary,
                            )
                        }
                        OutlinedButton(onClick = { onNavigate(route) }) {
                            Text("Open", color = TgkPalette.NeonCyan)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Primary PROFILE tab hub organizing Creator Readiness, Connected Accounts, Stream Analytics, and Security Settings.
 */
@Composable
fun ProfileHubScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val horizontalPadding = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(horizontal = horizontalPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "CREATOR PROFILE",
                        style = MaterialTheme.typography.labelMedium,
                        color = TgkPalette.AccentPurple,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "TGK Broadcast Account & System",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TgkPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Connected outputs: ${state.youtubeDestinationCount} YouTube · ${state.facebookDestinationCount} Facebook · ${state.customRtmpDestinationCount} Custom RTMP",
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onNavigate(TgkRoute.CreatorHub) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TgkPalette.ElectricBlue,
                                contentColor = TgkPalette.TextPrimary,
                            ),
                        ) {
                            Text("Creator Hub")
                        }
                        OutlinedButton(onClick = { onNavigate(TgkRoute.Settings) }) {
                            Text("Settings & Security", color = TgkPalette.NeonCyan)
                        }
                    }
                }
            }
        }

        val sections = listOf(
            Triple("Stream Analytics & Telemetry", "Bitrate, dropped frames, thermal headroom & battery metrics", TgkRoute.Analytics),
            Triple("Platform Account Authorizations", "Manage OAuth 2.0 PKCE YouTube channels & Facebook Pages", TgkRoute.Multistream),
            Triple("Studio Settings & Keystore Security", "Hardware encoder quota, Keystore encryption & privacy controls", TgkRoute.Settings),
        )

        sections.forEach { (title, subtitle, route) ->
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(title, style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                        }
                        OutlinedButton(onClick = { onNavigate(route) }) {
                            Text("Open", color = TgkPalette.NeonCyan)
                        }
                    }
                }
            }
        }
    }
}
