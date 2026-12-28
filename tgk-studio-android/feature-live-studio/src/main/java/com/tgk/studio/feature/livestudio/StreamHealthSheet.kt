package com.tgk.studio.feature.livestudio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.components.PrismBottomSheetContainer
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPrimaryButton
import com.tgk.studio.core.ui.components.PrismToggleSwitch
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.interaction.ChatPlatformSource
import com.tgk.studio.domain.interaction.UnifiedChatMessage
import java.text.NumberFormat

private enum class Rating { EXCELLENT, GOOD, POOR }

/** "Stream Health & Chat": real bitrate graph, per-channel status with viewers, and quick chat moderation. */
@Composable
fun StreamHealthSheet(
    ui: LiveStudioUiState,
    acct: AccountLiveUiState,
    viewers: Map<String, Long>,
    sample: LiveStudioViewModel.HealthSample,
    chat: List<UnifiedChatMessage>,
    onPin: (String) -> Unit,
    onHide: (String) -> Unit,
    onChatOnVideo: (Boolean) -> Unit,
    twitch: TwitchChatState,
    twitchSavedChannel: String,
    onTwitchConnect: (String) -> Unit,
    onTwitchDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sessions = acct.sessions.filter { it.phase != SessionPhase.FAILED }
    val rows = sessions.map { s ->
        val t = ui.multiOutput.telemetry[s.destinationId]
        val sinceMs = if (t != null && t.lastPacketAtEpochMs > 0L) System.currentTimeMillis() - t.lastPacketAtEpochMs else 0L
        val level = when {
            s.phase != SessionPhase.LIVE -> Level.WAIT
            t == null -> Level.WAIT
            sinceMs > 5_000L -> Level.BAD
            t.currentBandwidthBps < 300_000L -> Level.WARN
            else -> Level.OK
        }
        ChannelRow(s, level, (t?.currentBandwidthBps ?: 0L) / 1_000_000f, viewers[s.key])
    }
    val drop = ui.multiOutput.telemetry.values.let { all ->
        val sent = all.sumOf { it.framesSent }; val dropped = all.sumOf { it.droppedFrames }
        if (sent + dropped <= 0L) 0.0 else dropped * 100.0 / (sent + dropped)
    }
    val rating = when {
        rows.any { it.level == Level.BAD } || drop >= 2.0 -> Rating.POOR
        rows.any { it.level == Level.WARN } || drop >= 0.5 -> Rating.GOOD
        else -> Rating.EXCELLENT
    }
    val ratingColor = when (rating) { Rating.EXCELLENT -> Prism.NeonMint; Rating.GOOD -> Prism.SignalAmber; Rating.POOR -> Prism.BroadcastCrimson }
    val ratingText = when (rating) {
        Rating.EXCELLENT -> TgkI18n.t("Excellent", "Bahut badhiya")
        Rating.GOOD -> TgkI18n.t("Good", "Theek hai")
        Rating.POOR -> TgkI18n.t("Poor", "Kharab")
    }
    val nowMbps = sample.bitrateMbps.lastOrNull() ?: 0f

    PrismBottomSheetContainer(onDismiss = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(TgkI18n.t("Stream Health & Chat", "Stream Health aur Chat"), color = Prism.TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, modifier = Modifier.weight(1f))
                Row(
                    Modifier.clip(RoundedCornerShape(50)).border(1.dp, ratingColor, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(ratingColor))
                    Text(ratingText, color = ratingColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(TgkI18n.t("Bitrate & Performance", "Bitrate aur Performance"), color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text(
                            "%.1f Mbps • %s fps • %.1f%% Drop".format(nowMbps, if (sample.fps > 0) sample.fps.toString() else "—", drop),
                            color = Prism.NeonLime, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, style = Prism.Tabular,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Prism.NeonLime.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    BitrateChart(sample.bitrateMbps, sample.targetMbps)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatChip("Temp", sample.tempC?.let { "%.0f°C".format(it) } ?: "—")
                        StatChip(TgkI18n.t("Target", "Target"), if (sample.targetMbps > 0f) "%.1f Mbps".format(sample.targetMbps) else "—")
                        StatChip(TgkI18n.t("Quality", "Quality"), "${ui.controls.autoQualityPercent}%")
                    }
                }
            }

            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(TgkI18n.t("Live Channels Status", "Live channels ka status"), color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    if (rows.isEmpty()) {
                        Text(
                            TgkI18n.t("No login-based live is running.", "Abhi koi login wali live nahi chal rahi."),
                            color = Prism.TextSecondary, fontSize = 13.sp,
                        )
                    }
                    rows.forEach { r ->
                        val c = when (r.level) { Level.OK -> Prism.NeonMint; Level.WARN -> Prism.SignalAmber; Level.BAD -> Prism.BroadcastCrimson; Level.WAIT -> Prism.TextSecondary }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(c))
                            PlatformBadge(r.session.platform, 30.dp)
                            Column(Modifier.weight(1f)) {
                                Text(r.session.label, color = Prism.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                                Text(
                                    when (r.level) {
                                        Level.OK -> "Healthy • %.1f Mbps".format(r.mbps)
                                        Level.WARN -> TgkI18n.t("Low bitrate • %.1f Mbps", "Bitrate kam • %.1f Mbps").format(r.mbps)
                                        Level.BAD -> TgkI18n.t("Data stalled", "Data ruk gaya")
                                        Level.WAIT -> r.session.message
                                    },
                                    color = c, fontSize = 12.sp, maxLines = 1,
                                )
                            }
                            Text(
                                if (r.viewers != null) "${NumberFormat.getIntegerInstance().format(r.viewers)} viewers" else "—",
                                color = Prism.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, style = Prism.Tabular,
                            )
                        }
                    }
                }
            }

            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(TgkI18n.t("Unified Chat Moderation", "Chat moderation (sab ek jagah)"), color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text(TgkI18n.t("Chat on video", "Video par chat"), color = Prism.TextSecondary, fontSize = 12.sp)
                        Box(Modifier.padding(start = 8.dp)) { PrismToggleSwitch(ui.controls.chatOnVideo, onChatOnVideo) }
                    }
                    var twitchInput by androidx.compose.runtime.remember(twitchSavedChannel) { androidx.compose.runtime.mutableStateOf(twitchSavedChannel) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.OutlinedTextField(
                            value = twitchInput,
                            onValueChange = { twitchInput = it.take(26) },
                            label = { Text(TgkI18n.t("Twitch channel (optional)", "Twitch channel (optional)")) },
                            singleLine = true,
                            enabled = twitch.channel == null,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (twitch.channel == null) TgkI18n.t("Connect", "Jodo") else TgkI18n.t("Stop", "Band"),
                            color = Prism.NeonLime, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { if (twitch.channel == null) onTwitchConnect(twitchInput) else onTwitchDisconnect() }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    val twitchLine = when {
                        twitch.connected -> TgkI18n.t("Twitch chat connected (read-only).", "Twitch chat juda hai (sirf padhta hai).")
                        else -> twitch.status
                    }
                    if (twitchLine != null) Text(twitchLine, color = Prism.TextSecondary, fontSize = 12.sp)
                    if (chat.isEmpty()) {
                        Text(TgkI18n.t("No messages yet.", "Abhi koi message nahi."), color = Prism.TextSecondary, fontSize = 13.sp)
                    }
                    chat.takeLast(6).forEach { m ->
                        val badgeColor = when (m.platform) {
                            ChatPlatformSource.YOUTUBE -> Color(0xFFFF4B4B)
                            ChatPlatformSource.FACEBOOK_LIVE -> Color(0xFF4C9BFF)
                            ChatPlatformSource.TWITCH -> Color(0xFFAB7BFF)
                            else -> Prism.PrismCyan
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "[${m.sourceBadgeLabel()}] ${m.authorName}: ",
                                color = badgeColor, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
                                modifier = Modifier.weight(0.5f, fill = false),
                            )
                            Text(m.text, color = Prism.TextPrimary, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                            IconText(if (m.isHighlighted) "★" else "☆", if (m.isHighlighted) Prism.NeonLime else Prism.TextSecondary) { onPin(m.id) }
                            IconText("✕", Prism.TextSecondary) { onHide(m.id) }
                        }
                    }
                    Text(
                        TgkI18n.t(
                            "★ shows the message on the video • ✕ hides it from the video (it stays on the platform)",
                            "★ message video par dikhata hai • ✕ video se hata deta hai (platform par rehta hai)",
                        ),
                        color = Prism.TextSecondary, fontSize = 11.sp,
                    )
                }
            }
            PrismPrimaryButton(text = TgkI18n.t("Back to Studio", "Studio par wapas"), onClick = onDismiss)
        }
    }
}

private enum class Level { OK, WARN, BAD, WAIT }
private data class ChannelRow(val session: AccountLiveSession, val level: Level, val mbps: Float, val viewers: Long?)

@Composable
private fun IconText(symbol: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(symbol, color = color, fontSize = 17.sp)
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, Prism.HairlineBorder, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(label, color = Prism.TextSecondary, fontSize = 12.sp)
        Text(value, color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, style = Prism.Tabular)
    }
}

/** Line chart of the last ~2 minutes of outgoing bitrate (cyan) with the target as a dashed lime line. */
@Composable
private fun BitrateChart(values: List<Float>, target: Float) {
    Canvas(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF10121B))) {
        val grid = Color(0x22FFFFFF)
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
        for (i in 1..3) drawLine(grid, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), 1f, pathEffect = dash)
        if (values.size < 2) return@Canvas
        val top = maxOf(values.max(), target, 1f) * 1.15f
        fun y(v: Float) = size.height - (v / top).coerceIn(0f, 1f) * size.height
        val step = size.width / 59f
        val line = Path()
        values.forEachIndexed { i, v -> if (i == 0) line.moveTo(0f, y(v)) else line.lineTo(i * step, y(v)) }
        val fill = Path().apply {
            addPath(line)
            lineTo((values.size - 1) * step, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(Prism.NeonLime.copy(alpha = 0.35f), Color.Transparent)))
        if (target > 0f) drawLine(Prism.NeonLime, Offset(0f, y(target)), Offset(size.width, y(target)), 2f, pathEffect = dash)
        drawPath(line, Prism.PrismCyan, style = Stroke(width = 3f))
        drawCircle(Prism.PrismCyan, 5f, Offset((values.size - 1) * step, y(values.last())))
    }
}
