package com.tgk.studio.feature.home

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.GraphicEq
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
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.core.ui.components.PrismBadge
import com.tgk.studio.core.ui.components.PrismGlassCard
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
    val red = Prism.BroadcastCrimson

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Prism.ObsidianBg)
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
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(com.tgk.studio.core.ui.R.drawable.tgk_logo),
                        contentDescription = "TGK Studio",
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                    )
                    Text("TGK STUDIOS", style = MaterialTheme.typography.titleLarge, color = Prism.TextPrimary, fontWeight = FontWeight.ExtraBold)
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
                            .background(Prism.GraphiteCard)
                            .clickable { onNavigate(TgkRoute.Profile) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings", tint = Prism.TextPrimary)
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
                    .background(Brush.linearGradient(listOf(Color(0xFF141826), Color(0xFF1A1233), Color(0xFF08202A))))
                    .border(1.5.dp, Prism.RimBrush, RoundedCornerShape(20.dp)),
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
                            container = Prism.GraphiteCard,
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
                        listOf("16:9", "9:16", "Facecam", "Auto quality").forEach { tag -> PrismBadge(text = tag, dot = null) }
                    }
                }
            }
        }

        // Login platforms
        item {
            PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(TgkI18n.t("Where to go live", "Live karne ki jagah"), style = MaterialTheme.typography.titleMedium, color = Prism.TextPrimary)
                        TextButton(onClick = { onNavigate(TgkRoute.Profile) }) { Text("Login", color = Prism.NeonLime) }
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(TgkI18n.t("Scene edit", "Scene edit"), Icons.Outlined.ViewQuilt, Prism.PrismViolet, Modifier.weight(1f)) { onNavigate(TgkRoute.Scenes) }
                    QuickTile(TgkI18n.t("Overlays", "Overlays"), Icons.Outlined.Layers, Prism.PrismCyan, Modifier.weight(1f)) { onNavigate(TgkRoute.Overlays) }
                    QuickTile(TgkI18n.t("Audio", "Awaaz"), Icons.Outlined.GraphicEq, Prism.SignalAmber, Modifier.weight(1f)) { onNavigate(TgkRoute.Audio) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(TgkI18n.t("Chat", "Chat"), Icons.Outlined.Forum, Prism.NeonLime, Modifier.weight(1f)) { onNavigate(TgkRoute.Chat) }
                    QuickTile(TgkI18n.t("Multi-stream", "Multi-stream"), Icons.Outlined.Hub, Prism.NeonMint, Modifier.weight(1f)) { onNavigate(TgkRoute.Multistream) }
                    QuickTile(TgkI18n.t("Settings", "Settings"), Icons.Outlined.Settings, Prism.TextSecondary, Modifier.weight(1f)) { onNavigate(TgkRoute.Settings) }
                }
            }
        }

        // Device health
        item {
            PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Phone ki haalat", style = MaterialTheme.typography.titleMedium, color = Prism.TextPrimary)
                    TelemetryStatusRow(
                        label = "Microphone",
                        value = "${state.activeMicName} · ${if (state.micPermissionGranted) "${"%.0f".format(state.micRmsDbfs)} dBFS" else "Permission chahiye"}",
                        accent = Prism.NeonLime,
                    )
                    TelemetryStatusRow(label = "Network", value = state.networkQualityLabel, accent = Prism.PrismCyan)
                    TelemetryStatusRow(
                        label = "Temperature",
                        value = state.deviceTemperatureLabel,
                        accent = if (state.thermalHeadroomPercent >= 70) Prism.NeonLime else Prism.SignalAmber,
                    )
                    TelemetryStatusRow(
                        label = "Encoders",
                        value = "${state.hardwareEncodersActive}/${state.hardwareEncodersMax}",
                        accent = Prism.PrismViolet,
                    )
                }
            }
        }

        // Scenes
        if (state.savedScenes.isNotEmpty()) {
            item {
                PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("My Scenes (${state.savedScenes.size})", style = MaterialTheme.typography.titleMedium, color = Prism.TextPrimary)
                            TextButton(onClick = { onNavigate(TgkRoute.Scenes) }) { Text("Edit", color = Prism.NeonLime) }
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
                                    border = BorderStroke(1.dp, if (active) Prism.NeonLime else Prism.HairlineBorder),
                                ) {
                                    Text(
                                        text = scene.name.take(18),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (active) Prism.NeonLime else Prism.TextSecondary,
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
            PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Pichhli streams", style = MaterialTheme.typography.titleMedium, color = Prism.TextPrimary)
                        TextButton(onClick = { onNavigate(TgkRoute.Recordings) }) { Text("Recordings", color = Prism.NeonLime) }
                    }
                    if (state.recentSessions.isEmpty()) {
                        Text(
                            text = TgkI18n.t("No streams yet. Tap Game Live above and start your first stream.", "Abhi koi stream nahi. Upar Game Live dabao aur pehli stream shuru karo."),
                            style = MaterialTheme.typography.bodySmall,
                            color = Prism.TextSecondary,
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
        shape = RoundedCornerShape(50),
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
        Text(title, style = MaterialTheme.typography.labelSmall, color = Prism.TextSecondary, maxLines = 1)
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
            color = Prism.TextSecondary,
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
            color = Prism.TextPrimary,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = Prism.TextSecondary,
        )
    }
}
