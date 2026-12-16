package com.tgk.studio.feature.home

import com.tgk.studio.core.i18n.TgkI18n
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.ViewQuilt
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.tgk.studio.domain.studio.BroadcastStreamingMode

@Composable
fun HomeDashboardScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val horizontalPadding = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 16.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 20.dp
        StudioLayoutMode.TABLET_PORTRAIT, StudioLayoutMode.TABLET_LANDSCAPE -> 28.dp
    }
    val red = Color(0xFFE53935)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(horizontal = horizontalPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Top bar: logo, live badge, settings
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(TgkPalette.ElectricBlue.copy(alpha = 0.18f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("TGK", style = MaterialTheme.typography.labelLarge, color = TgkPalette.NeonCyan, fontWeight = FontWeight.ExtraBold)
                    }
                    Text("TGK Studio", style = MaterialTheme.typography.titleLarge, color = TgkPalette.TextPrimary, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.isLive) {
                        Text(
                            text = "● LIVE",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .background(red, RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(TgkPalette.SurfacePanel)
                            .clickable { onNavigate(TgkRoute.Profile) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings", tint = TgkPalette.TextPrimary)
                    }
                }
            }
        }

        // Hero: Go Live
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF1B2A55), Color(0xFF3B1E6B), Color(0xFF0E3B4F)))),
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = if (state.isLive) TgkI18n.t("You are live now", "Aap abhi Live ho") else TgkI18n.t("Go Live", "Live jao"),
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = if (state.isLive) state.streamConnectionLabel
                        else TgkI18n.t("With Google / Facebook login, no stream key. 16:9 and 9:16 together.", "Google / Facebook login se, stream key ke bina. 16:9 aur 9:16 dono ek saath."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroButton(
                            title = if (state.isLive) "Live screen" else "Game Live",
                            icon = Icons.Outlined.SportsEsports,
                            container = red,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (state.isLive) {
                                onNavigate(TgkRoute.LiveStudio)
                            } else {
                                viewModel.prepareBroadcastMode(BroadcastStreamingMode.SCREEN_GAME)
                                onNavigate(TgkRoute.StreamSetup)
                            }
                        }
                        HeroButton(
                            title = "Camera Live",
                            icon = Icons.Outlined.Videocam,
                            container = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (state.isLive) {
                                onNavigate(TgkRoute.LiveStudio)
                            } else {
                                viewModel.prepareBroadcastMode(BroadcastStreamingMode.CAMERA)
                                onNavigate(TgkRoute.StreamSetup)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("16:9", "9:16", "Facecam", "Auto quality").forEach { tag ->
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier
                                    .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // Login platforms
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(TgkI18n.t("Where to go live", "Live karne ki jagah"), style = MaterialTheme.typography.titleMedium, color = TgkPalette.TextPrimary)
                        TextButton(onClick = { onNavigate(TgkRoute.Profile) }) { Text("Login", color = TgkPalette.NeonCyan) }
                    }
                    DestinationSummaryRow(
                        label = "YouTube",
                        detail = if (state.youtubeDestinationCount > 0) "${state.youtubeDestinationCount} connected" else TgkI18n.t("Log in", "Login karo"),
                    )
                    DestinationSummaryRow(
                        label = "Facebook Live",
                        detail = if (state.facebookDestinationCount > 0) "${state.facebookDestinationCount} page(s)" else TgkI18n.t("Log in", "Login karo"),
                    )
                    DestinationSummaryRow(
                        label = "Custom RTMP",
                        detail = if (state.customRtmpDestinationCount > 0) "${state.customRtmpDestinationCount} saved" else TgkI18n.t("None", "Koi nahi"),
                    )
                }
            }
        }

        // Quick tiles
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile("Scene edit", Icons.Outlined.ViewQuilt, Color(0xFF7C4DFF), Modifier.weight(1f)) { onNavigate(TgkRoute.Scenes) }
                QuickTile("Overlays", Icons.Outlined.Layers, Color(0xFF00ACC1), Modifier.weight(1f)) { onNavigate(TgkRoute.Overlays) }
                QuickTile("Chat", Icons.Outlined.Forum, Color(0xFF1E88E5), Modifier.weight(1f)) { onNavigate(TgkRoute.Chat) }
                QuickTile("Multi", Icons.Outlined.Hub, Color(0xFF8E24AA), Modifier.weight(1f)) { onNavigate(TgkRoute.Multistream) }
                QuickTile("Videos", Icons.Outlined.Movie, Color(0xFF546E7A), Modifier.weight(1f)) { onNavigate(TgkRoute.Recordings) }
            }
        }

        // Device health
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Phone ki haalat", style = MaterialTheme.typography.titleMedium, color = TgkPalette.TextPrimary)
                    TelemetryStatusRow(
                        label = "Microphone",
                        value = "${state.activeMicName} · ${if (state.micPermissionGranted) "${"%.0f".format(state.micRmsDbfs)} dBFS" else "Permission chahiye"}",
                        accent = TgkPalette.NeonCyan,
                    )
                    TelemetryStatusRow(label = "Network", value = state.networkQualityLabel, accent = TgkPalette.ElectricBlue)
                    TelemetryStatusRow(
                        label = "Temperature",
                        value = state.deviceTemperatureLabel,
                        accent = if (state.thermalHeadroomPercent >= 70) TgkPalette.NeonCyan else TgkPalette.SignalWarning,
                    )
                    TelemetryStatusRow(
                        label = "Encoders",
                        value = "${state.hardwareEncodersActive}/${state.hardwareEncodersMax}",
                        accent = TgkPalette.AccentPurple,
                    )
                }
            }
        }

        // Scenes
        if (state.savedScenes.isNotEmpty()) {
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("My Scenes (${state.savedScenes.size})", style = MaterialTheme.typography.titleMedium, color = TgkPalette.TextPrimary)
                            TextButton(onClick = { onNavigate(TgkRoute.Scenes) }) { Text("Edit", color = TgkPalette.NeonCyan) }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.savedScenes.forEach { scene ->
                                val active = scene.id == state.activeSceneId
                                OutlinedButton(
                                    onClick = {
                                        viewModel.selectSavedScene(scene.id)
                                        onNavigate(TgkRoute.LiveStudio)
                                    },
                                    border = BorderStroke(1.dp, if (active) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                                ) {
                                    Text(
                                        text = scene.name.take(18),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (active) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent streams
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Pichhli streams", style = MaterialTheme.typography.titleMedium, color = TgkPalette.TextPrimary)
                        TextButton(onClick = { onNavigate(TgkRoute.Recordings) }) { Text("Recordings", color = TgkPalette.NeonCyan) }
                    }
                    if (state.recentSessions.isEmpty()) {
                        Text(
                            text = TgkI18n.t("No streams yet. Tap Game Live above and start your first stream.", "Abhi koi stream nahi. Upar Game Live dabao aur pehli stream shuru karo."),
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                    } else {
                        state.recentSessions.take(3).forEach { session ->
                            DestinationSummaryRow(label = session.title, detail = "${session.mode.displayName} · ${session.statusLabel}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroButton(
    title: String,
    icon: ImageVector,
    container: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = Color.White),
        modifier = modifier.height(54.dp),
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun QuickTile(
    title: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = color)
        }
        Text(title, style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary, maxLines = 1)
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
