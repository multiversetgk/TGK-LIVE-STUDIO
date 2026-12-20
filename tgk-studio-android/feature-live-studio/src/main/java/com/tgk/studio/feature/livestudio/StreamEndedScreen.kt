package com.tgk.studio.feature.livestudio

import android.content.Context
import android.os.Environment
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.recording.RecordingPaths
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPrimaryButton
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.multioutput.DestinationPlatform
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class StreamEndedViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val accountLive: AccountLiveController,
) : ViewModel() {
    val summary: StateFlow<LiveSummary?> = accountLive.summary

    fun markShown() = accountLive.markSummaryShown()
    fun clear() = accountLive.clearSummary()

    /** Newest local MP4 written since the live started (null if none was recorded). */
    fun recordingSince(startedAtMs: Long): File? {
        val base = ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: ctx.filesDir
        val dir = File(base, RecordingPaths.SUBDIR)
        return dir.listFiles { f -> f.isFile && f.extension.equals(RecordingPaths.FILE_EXTENSION, true) && f.length() > 0 }
            ?.filter { it.lastModified() >= startedAtMs }
            ?.maxByOrNull { it.lastModified() }
    }
}

@Composable
fun StreamEndedScreen(
    onNavigate: (TgkRoute) -> Unit,
    viewModel: StreamEndedViewModel = hiltViewModel(),
) {
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.markShown() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val s = summary

    Column(Modifier.fillMaxSize().background(Prism.ObsidianBg)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SuccessCheck()
            Text(TgkI18n.t("Stream Ended", "Stream Khatam"), color = Prism.TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp)
            Text(
                "TGK STUDIO  •  " + if ((s?.channels?.size ?: 0) > 1) TgkI18n.t("Multi-Stream Completed", "Multi-Stream Poori Hui") else TgkI18n.t("Live Completed", "Live Poori Hui"),
                color = Prism.TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
            if (s == null) {
                Text(
                    TgkI18n.t("No summary is available for this session.", "Is session ka summary available nahi hai."),
                    color = Prism.TextSecondary, fontSize = 13.sp,
                )
            } else {
                val dateFmt = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
                val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                Text(
                    "${TgkI18n.t("Streamed on", "Stream kiya")} ${dateFmt.format(Date(s.startedAtMs))} • ${timeFmt.format(Date(s.startedAtMs))} - ${timeFmt.format(Date(s.endedAtMs))}",
                    color = Prism.TextSecondary, fontSize = 12.sp,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricTile(TgkI18n.t("Duration", "Duration"), formatClock(s.endedAtMs - s.startedAtMs), Prism.PrismCyan, Modifier.weight(1f))
                    MetricTile(
                        TgkI18n.t("Peak Viewers", "Peak Viewers"),
                        if (s.viewersKnown) NumberFormat.getIntegerInstance().format(s.peakViewers) else "—",
                        Prism.PrismCyan, Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricTile(TgkI18n.t("Channels", "Channels"), s.channels.size.toString(), Prism.NeonLime, Modifier.weight(1f))
                    MetricTile(
                        TgkI18n.t("Quality", "Quality"),
                        "${s.shortHeight}p${s.fps} • %.1f Mbps".format(s.targetBitrateKbps / 1000f),
                        Prism.NeonMint, Modifier.weight(1f), small = true,
                    )
                }
                PrismGlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(TgkI18n.t("Platform Breakdown", "Platform Breakdown"), color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        s.channels.forEach { c ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PlatformBadge(c.platform)
                                Text(c.label, color = Prism.TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                                if (c.watchUrl != null) {
                                    Text(
                                        TgkI18n.t("Watch", "Dekho"),
                                        color = Prism.NeonLime, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .border(1.dp, Prism.NeonLime.copy(alpha = 0.6f), RoundedCornerShape(50))
                                            .clickable {
                                                runCatching {
                                                    ctx.startActivity(
                                                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(c.watchUrl))
                                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                                Text(
                                    if (c.peakViewers != null) "${NumberFormat.getIntegerInstance().format(c.peakViewers)} ${TgkI18n.t("peak viewers", "peak viewers")}" else "—",
                                    color = Prism.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, style = Prism.Tabular,
                                )
                            }
                        }
                        if (!s.viewersKnown) {
                            Text(
                                TgkI18n.t(
                                    "Viewer numbers come from the platform while live; none were reported this time.",
                                    "Viewer numbers live ke dauran platform se aate hain; is baar koi report nahi hua.",
                                ),
                                color = Prism.TextSecondary, fontSize = 11.sp,
                            )
                        }
                    }
                }
                val rec = remember(s.startedAtMs) { viewModel.recordingSince(s.startedAtMs) }
                if (rec != null) {
                    PrismGlassCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(TgkI18n.t("Local Recording Saved", "Local Recording Save Hui"), color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("MP4 (${Formatter.formatShortFileSize(ctx, rec.length())})", color = Prism.TextSecondary, fontSize = 13.sp)
                            }
                            Text(
                                TgkI18n.t("Open", "Kholo"),
                                color = Prism.NeonLime, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .border(1.dp, Prism.NeonLime.copy(alpha = 0.6f), RoundedCornerShape(50))
                                    .clickable { onNavigate(TgkRoute.Recordings) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrismPrimaryButton(
                text = TgkI18n.t("Back to Home", "Home par wapas"),
                onClick = { viewModel.clear(); onNavigate(TgkRoute.Home) },
            )
            val links = s?.channels?.mapNotNull { it.watchUrl }.orEmpty()
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, Prism.HairlineBorder, RoundedCornerShape(14.dp))
                    .clickable {
                        if (links.isNotEmpty()) {
                            // Share the replay link(s) of this live.
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(android.content.Intent.EXTRA_TEXT, links.joinToString("\n"))
                            runCatching {
                                ctx.startActivity(
                                    android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        } else {
                            viewModel.clear(); onNavigate(TgkRoute.Recordings)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (links.isNotEmpty()) TgkI18n.t("Share live link", "Live ka link share karo") else TgkI18n.t("My recordings", "Meri recordings"),
                    color = Prism.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                )
            }
        }
    }
}

@Composable
private fun SuccessCheck() {
    Box(Modifier.size(110.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(104.dp).shadow(24.dp, CircleShape, ambientColor = Prism.NeonMint, spotColor = Prism.NeonMint)) {
            drawCircle(Prism.NeonMint, style = Stroke(width = 6.dp.toPx()))
            val p = Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.52f)
                lineTo(size.width * 0.44f, size.height * 0.67f)
                lineTo(size.width * 0.72f, size.height * 0.36f)
            }
            drawPath(p, Color(0xFFD9FFE9), style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, accent: Color, modifier: Modifier, small: Boolean = false) {
    PrismGlassCard(modifier, isHighlighted = true) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                Text(label, color = Prism.TextSecondary, fontSize = 13.sp)
            }
            Text(
                value,
                color = Prism.TextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (small) 17.sp else 28.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun PlatformBadge(platform: DestinationPlatform, size: androidx.compose.ui.unit.Dp = 28.dp) {
    val (bg, text) = when (platform) {
        DestinationPlatform.YOUTUBE -> Color(0xFFFF0000) to "▶"
        DestinationPlatform.FACEBOOK_LIVE -> Color(0xFF1877F2) to "f"
        else -> Prism.GraphiteCard to "•"
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(bg), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = (size.value / 2).sp)
    }
}

private fun formatClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
}
