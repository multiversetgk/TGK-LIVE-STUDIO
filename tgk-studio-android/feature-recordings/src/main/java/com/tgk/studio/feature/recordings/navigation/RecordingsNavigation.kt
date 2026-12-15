package com.tgk.studio.feature.recordings.navigation

import com.tgk.studio.core.i18n.TgkI18n
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.feature.recordings.RecordingItem
import com.tgk.studio.feature.recordings.RecordingsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun NavGraphBuilder.recordingsScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Recordings> {
        RecordingsScreen(layoutMode = layoutMode)
    }
}

@Composable
fun RecordingsScreen(
    layoutMode: StudioLayoutMode,
    viewModel: RecordingsViewModel = hiltViewModel(),
) {
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<RecordingItem?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Local MP4 Recordings",
                    style = MaterialTheme.typography.titleLarge,
                    color = TgkPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = TgkI18n.t("Add \"Local MP4 Record\" in Live Studio > Multi-Output and tap Go Live; an MP4 of the same quality as the stream is saved here.", "Live Studio > Multi-Output me \"Local MP4 Record\" add karo aur Go Live dabao; stream ke saath same quality ki MP4 file yahan save hoti hai."),
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextSecondary,
                )
                Text(
                    text = "Used: ${Formatter.formatShortFileSize(context, state.totalBytes)} · Free: ${Formatter.formatShortFileSize(context, state.freeBytes)} · ${state.items.size} files",
                    style = MaterialTheme.typography.labelMedium,
                    color = TgkPalette.NeonCyan,
                )
            }
        }

        if (state.items.isEmpty() && !state.loading) {
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(TgkI18n.t("No recordings yet", "Abhi koi recording nahi hai"), style = MaterialTheme.typography.titleMedium, color = TgkPalette.TextPrimary)
                        Text(
                            TgkI18n.t("The file is finalized when you tap Stop All. Very short or empty files are removed automatically.", "Recording tab Stop All karne par file finalize hoti hai. Bahut chhoti ya khali files automatically hata di jaati hain."),
                            style = MaterialTheme.typography.bodySmall,
                            color = TgkPalette.TextSecondary,
                        )
                    }
                }
            }
        }

        items(state.items, key = { it.file.absolutePath }) { item ->
            RecordingCard(
                item = item,
                onPlay = { openFile(context, item, Intent.ACTION_VIEW) },
                onShare = { openFile(context, item, Intent.ACTION_SEND) },
                onDelete = { pendingDelete = item },
            )
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Recording delete karein?") },
            text = { Text(target.name) },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(target); pendingDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RecordingCard(
    item: RecordingItem,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val date = remember(item.modifiedMs) {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(item.modifiedMs))
    }
    Surface(
        color = TgkPalette.SurfacePanel,
        border = BorderStroke(1.dp, TgkPalette.BorderHairline),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(
                "$date · ${formatDuration(item.durationMs)} · ${Formatter.formatShortFileSize(context, item.sizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = TgkPalette.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPlay, border = BorderStroke(1.dp, TgkPalette.NeonCyan)) {
                    Text("Play", color = TgkPalette.NeonCyan)
                }
                OutlinedButton(onClick = onShare, border = BorderStroke(1.dp, TgkPalette.ElectricBlue)) {
                    Text("Share", color = TgkPalette.ElectricBlue)
                }
                OutlinedButton(onClick = onDelete, border = BorderStroke(1.dp, TgkPalette.SignalCritical)) {
                    Text("Delete", color = TgkPalette.SignalCritical)
                }
            }
        }
    }
}

private fun formatDuration(ms: Long?): String {
    if (ms == null) return "--:--"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

private fun openFile(context: Context, item: RecordingItem, action: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.recordings.fileprovider", item.file)
    val base = Intent(action).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (action == Intent.ACTION_SEND) {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
        } else {
            setDataAndType(uri, "video/mp4")
        }
    }
    val intent = if (action == Intent.ACTION_SEND) Intent.createChooser(base, "Share recording") else base
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No installed app can handle this; nothing else to do.
    }
}
