package com.tgk.studio.feature.livestudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import kotlinx.coroutines.delay

/**
 * What the LIVE tab shows while a live is running (Prism style): timer + viewers + a red End button on top, the picture,
 * the channels' status, the latest chat, and five round buttons at the bottom. All the old controls are still one tap
 * away behind "More".
 */
@Composable
internal fun LiveRunning(
    state: LiveStudioUiState,
    viewModel: LiveStudioViewModel,
    onEnd: () -> Unit,
    onChat: () -> Unit,
    onAudio: () -> Unit,
    onMore: () -> Unit,
) {
    val acct by viewModel.accountLiveState.collectAsStateWithLifecycle()
    val viewers by viewModel.liveViewers.collectAsStateWithLifecycle()
    val chat by viewModel.chatMessages.collectAsStateWithLifecycle()
    val form by viewModel.liveForm.collectAsStateWithLifecycle()

    val liveSince = state.multiOutput.statuses.values
        .filterIsInstance<OutputConnectionStatus.Live>()
        .minOfOrNull { it.startedAtEpochMs }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val timer = if (liveSince != null) elapsedText(now - liveSince) else "00:00"
    val viewerTotal = if (viewers.isEmpty()) null else viewers.values.sum()
    val mic = state.audio.inputBuses.firstOrNull { it.busId == AudioStudioState.BUS_MICROPHONE }
    val micOn = mic?.isMuted != true

    Column(
        Modifier
            .fillMaxSize()
            .background(Prism.ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top: red dot + timer + viewers, End on the right.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Prism.BroadcastCrimson))
            Spacer(Modifier.width(8.dp))
            Text(timer, color = Prism.TextPrimary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(14.dp))
            Text(
                "\uD83D\uDC64 ${viewerTotal?.toString() ?: "—"}",
                color = Prism.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Prism.BroadcastCrimson)
                    .clickable(onClick = onEnd)
                    .padding(horizontal = 22.dp, vertical = 9.dp),
            ) {
                Text(TgkI18n.t("End", "Band"), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }

        // The picture the viewers get (16:9, or 9:16 when only vertical is live).
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val portraitOnly = form.portraitOnly
            Box(
                Modifier
                    .then(if (portraitOnly) Modifier.fillMaxHeight(0.38f).aspectRatio(9f / 16f) else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    .clip(RoundedCornerShape(16.dp))
                    .background(Prism.GraphiteCard)
                    .border(1.dp, Prism.HairlineBorder, RoundedCornerShape(16.dp)),
            ) {
                ScenePreviewSurface(
                    previewId = if (portraitOnly) "portrait" else "landscape",
                    controller = viewModel.previewController,
                    sceneRunning = state.isMasterRunning,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Channel status + one health line.
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            acct.sessions.forEach { s ->
                Text(
                    "${s.label} · ${s.message}",
                    color = if (s.phase == SessionPhase.FAILED) Prism.BroadcastCrimson else Prism.TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
            Text(
                "${state.controls.fps} fps · ${state.controls.bitrateKbps} kbps · " +
                    TgkI18n.t("dropped ${state.totalDroppedFrames}", "drop ${state.totalDroppedFrames}"),
                color = Prism.TextSecondary,
                style = MaterialTheme.typography.labelSmall,
            )
        }

        // Latest chat (all platforms together).
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Prism.GraphiteCard)
                .border(1.dp, Prism.HairlineBorder, RoundedCornerShape(16.dp))
                .padding(12.dp),
        ) {
            if (chat.isEmpty()) {
                Text(
                    TgkI18n.t("Chat from all your channels shows here.", "Aapke sab channels ki chat yahan dikhegi."),
                    color = Prism.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), reverseLayout = true) {
                    items(chat.takeLast(30).reversed()) { m ->
                        val badgeColor = when (m.platform) {
                            com.tgk.studio.domain.interaction.ChatPlatformSource.YOUTUBE -> Color(0xFFFF4B4B)
                            com.tgk.studio.domain.interaction.ChatPlatformSource.FACEBOOK_LIVE -> Color(0xFF4C9BFF)
                            com.tgk.studio.domain.interaction.ChatPlatformSource.TWITCH -> Color(0xFFAB7BFF)
                            else -> Prism.PrismCyan
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                m.sourceBadgeLabel(),
                                color = badgeColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(badgeColor.copy(alpha = 0.16f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                            Text(
                                "${m.authorName}: ${m.text}",
                                color = Prism.TextPrimary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        // Five round buttons, like Prism.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundAction(
                icon = if (micOn) Icons.Filled.Mic else Icons.Filled.MicOff,
                label = if (micOn) TgkI18n.t("Mic", "Mic") else TgkI18n.t("Muted", "Mute"),
                highlight = !micOn,
                onClick = viewModel::toggleMicMute,
            )
            RoundAction(Icons.Filled.Chat, TgkI18n.t("Chat", "Chat"), false, onChat)
            RoundAction(Icons.Filled.Tune, TgkI18n.t("Audio", "Audio"), false, onAudio)
            RoundAction(Icons.Filled.Flag, TgkI18n.t("Marker", "Marker"), false, viewModel::addMarker)
            RoundAction(Icons.Filled.MoreHoriz, TgkI18n.t("More", "Aur"), false, onMore)
        }
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, highlight: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (highlight) Prism.BroadcastCrimson else Prism.GraphiteCard)
                .border(1.dp, Prism.HairlineBorder, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = Prism.TextPrimary, modifier = Modifier.size(24.dp))
        }
        Text(label, color = Prism.TextSecondary, style = MaterialTheme.typography.labelSmall)
    }
}

private fun elapsedText(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
