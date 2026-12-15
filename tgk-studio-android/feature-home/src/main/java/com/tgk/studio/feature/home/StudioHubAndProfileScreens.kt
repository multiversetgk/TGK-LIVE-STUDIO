package com.tgk.studio.feature.home

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.ViewQuilt
import androidx.compose.ui.draw.clip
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
private data class StudioTile(
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val color: androidx.compose.ui.graphics.Color,
    val route: TgkRoute,
)

@Composable
fun StudioHubScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val horizontalPadding = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp
    val icons = androidx.compose.material.icons.Icons.Outlined

    val tiles = listOf(
        StudioTile("Live", "Game ya camera live", icons.Videocam, androidx.compose.ui.graphics.Color(0xFFE53935), TgkRoute.LiveStudio),
        StudioTile("Scene edit", TgkI18n.t("${state.savedScenes.size} scenes · set the layout", "${state.savedScenes.size} scene · layout set karo"), icons.ViewQuilt, androidx.compose.ui.graphics.Color(0xFF7C4DFF), TgkRoute.Scenes),
        StudioTile("Overlays", "Text, image, GIF, HTML", icons.Layers, androidx.compose.ui.graphics.Color(0xFF00ACC1), TgkRoute.Overlays),
        StudioTile("Audio", state.activeMicName, icons.GraphicEq, androidx.compose.ui.graphics.Color(0xFF43A047), TgkRoute.Audio),
        StudioTile("Video", "Camera aur encoder", icons.CameraAlt, androidx.compose.ui.graphics.Color(0xFFFB8C00), TgkRoute.Video),
        StudioTile("Chat", "YouTube / Facebook chat", icons.Forum, androidx.compose.ui.graphics.Color(0xFF1E88E5), TgkRoute.Chat),
        StudioTile("Multi-stream", "Stream key se outputs", icons.Hub, androidx.compose.ui.graphics.Color(0xFF8E24AA), TgkRoute.Multistream),
        StudioTile("Recordings", "Saved videos", icons.Movie, androidx.compose.ui.graphics.Color(0xFF546E7A), TgkRoute.Recordings),
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(horizontal = horizontalPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Studio",
                style = MaterialTheme.typography.headlineSmall,
                color = TgkPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
            )
        }
        tiles.chunked(2).forEach { pair ->
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { tile ->
                        Surface(
                            onClick = { onNavigate(tile.route) },
                            color = TgkPalette.SurfacePanel,
                            border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                androidx.compose.foundation.layout.Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(tile.color.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    androidx.compose.material3.Icon(tile.icon, contentDescription = null, tint = tile.color)
                                }
                                Text(
                                    tile.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TgkPalette.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    tile.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TgkPalette.TextSecondary,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                    if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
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
