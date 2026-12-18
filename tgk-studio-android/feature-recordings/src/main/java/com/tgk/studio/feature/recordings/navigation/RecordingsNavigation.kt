package com.tgk.studio.feature.recordings.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPillChip
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.feature.recordings.MarkerListItem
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

private enum class LibraryTab { RECORDINGS, STORAGE }

/** "Studio Library": recordings, overlay/clip assets and storage, in the TGK dark-prism style. */
@Composable
fun RecordingsScreen(
    layoutMode: StudioLayoutMode,
    viewModel: RecordingsViewModel = hiltViewModel(),
) {
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<RecordingItem?>(null) }
    var tab by remember { mutableStateOf(LibraryTab.RECORDINGS) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Prism.ObsidianBg)
            .padding(horizontal = pad),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    TgkI18n.t("Studio Library", "Studio Library"),
                    color = Prism.TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Prism.NeonLime).padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Outlined.SportsEsports, null, tint = Prism.ObsidianBg, modifier = Modifier.size(18.dp))
                    Text("TGK STUDIO", color = Prism.ObsidianBg, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrismPillChip(TgkI18n.t("Recordings", "Recordings"), tab == LibraryTab.RECORDINGS, { tab = LibraryTab.RECORDINGS }, icon = Icons.Outlined.Videocam)
                PrismPillChip(TgkI18n.t("Storage", "Storage"), tab == LibraryTab.STORAGE, { tab = LibraryTab.STORAGE }, icon = Icons.Outlined.Storage)
            }
        }
        when (tab) {
            LibraryTab.RECORDINGS -> {
                item {
                    Text(
                        "${TgkI18n.t("RECENT RECORDINGS", "HAAL KI RECORDINGS")} (${state.items.size})",
                        color = Prism.TextSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp,
                    )
                }
                if (state.items.isEmpty() && !state.loading) {
                    item {
                        PrismGlassCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(TgkI18n.t("No recordings yet", "Abhi koi recording nahi hai"), color = Prism.TextPrimary, fontWeight = FontWeight.Bold)
                                Text(
                                    TgkI18n.t(
                                        "Open the Live tab and tap Record (works with or without going live). An MP4 of the same quality as the stream is saved here when you stop.",
                                        "Live tab me Record dabao (live jaye bina bhi chalta hai). Stop karne par stream jaisi quality ki MP4 yahan save ho jati hai.",
                                    ),
                                    color = Prism.TextSecondary, fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
                items(state.items, key = { it.file.absolutePath }) { item ->
                    RecordingCard(
                        item = item,
                        thumb = { viewModel.thumbnail(item) },
                        onPlay = { openFile(context, item, Intent.ACTION_VIEW) },
                        onShare = { openFile(context, item, Intent.ACTION_SEND) },
                        onDelete = { pendingDelete = item },
                    )
                }
                if (state.markerLists.isNotEmpty()) {
                    item {
                        Text(
                            "${TgkI18n.t("MARKERS", "MARKERS")} (${state.markerLists.size})",
                            color = Prism.TextSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp,
                        )
                    }
                    items(state.markerLists, key = { it.file.absolutePath }) { m ->
                        MarkerListCard(m, onDelete = { viewModel.deleteMarkerList(m) })
                    }
                }
            }
            LibraryTab.STORAGE -> {
                item { StorageCard(state.deviceTotalBytes, state.freeBytes, state.totalBytes, onClean = viewModel::cleanCache) }
                item {
                PrismGlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StorageLine(TgkI18n.t("Recordings", "Recordings"), Formatter.formatShortFileSize(context, state.totalBytes))
                        StorageLine(TgkI18n.t("Temporary cache", "Temporary cache"), Formatter.formatShortFileSize(context, state.cacheBytes))
                        StorageLine(TgkI18n.t("Free on device", "Device me khali"), Formatter.formatShortFileSize(context, state.freeBytes))
                    }
                }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Prism.GraphiteCard,
            title = { Text(TgkI18n.t("Delete this recording?", "Recording delete karein?"), color = Prism.TextPrimary) },
            text = { Text(target.name, color = Prism.TextSecondary) },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(target); pendingDelete = null }) { Text(TgkI18n.t("Delete", "Hatao"), color = Prism.BroadcastCrimson) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(TgkI18n.t("Cancel", "Nahi"), color = Prism.TextSecondary) } },
        )
    }
}

@Composable
private fun MarkerListCard(item: MarkerListItem, onDelete: () -> Unit) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val date = remember(item.modifiedMs) { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(item.modifiedMs)) }
    PrismGlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(date, color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(item.text.trim(), color = Prism.TextSecondary, fontSize = 13.sp, maxLines = 8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (copied) TgkI18n.t("Copied", "Copy ho gaya") else TgkI18n.t("Copy chapters", "Chapters copy karo"),
                    color = Prism.NeonLime, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .border(1.dp, Prism.NeonLime.copy(alpha = 0.6f), RoundedCornerShape(50))
                        .clickable {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(item.text.trim()))
                            copied = true
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
                Text(
                    TgkI18n.t("Delete", "Hatao"),
                    color = Prism.BroadcastCrimson, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onDelete).padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun StorageLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Prism.TextSecondary, fontSize = 14.sp)
        Text(value, color = Prism.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
private fun StorageCard(deviceTotal: Long, free: Long, recordings: Long, onClean: () -> Unit) {
    val context = LocalContext.current
    val used = (deviceTotal - free).coerceAtLeast(0L)
    val fraction = if (deviceTotal > 0) (used.toFloat() / deviceTotal).coerceIn(0f, 1f) else 0f
    PrismGlassCard(Modifier.fillMaxWidth(), isHighlighted = true) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Storage, null, tint = Prism.TextSecondary, modifier = Modifier.size(28.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        "${TgkI18n.t("Local Storage", "Local Storage")} • ${Formatter.formatShortFileSize(context, used)} ${TgkI18n.t("Used", "Use")}",
                        color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    )
                    Text(
                        "${Formatter.formatShortFileSize(context, free)} ${TgkI18n.t("Free", "Khali")} • ${TgkI18n.t("Recordings", "Recordings")} ${Formatter.formatShortFileSize(context, recordings)}",
                        color = Prism.TextSecondary, fontSize = 12.sp,
                    )
                }
                Text(
                    TgkI18n.t("Clean Cache", "Cache saaf"),
                    color = Prism.NeonLime, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .border(1.dp, Prism.NeonLime.copy(alpha = 0.6f), RoundedCornerShape(50))
                        .clickable(onClick = onClean)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color0F)) {
                Box(Modifier.fillMaxWidth(fraction.coerceAtLeast(0.02f)).height(6.dp).clip(CircleShape).background(Prism.PrismCyan))
            }
        }
    }
}

private val Color0F = androidx.compose.ui.graphics.Color(0xFF0D0F17)

@Composable
private fun RecordingCard(
    item: RecordingItem,
    thumb: suspend () -> Bitmap?,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val date = remember(item.modifiedMs) {
        SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault()).format(Date(item.modifiedMs))
    }
    val bitmap by produceState<Bitmap?>(null, item.file.absolutePath) { value = thumb() }
    var menu by remember { mutableStateOf(false) }
    PrismGlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .width(150.dp)
                    .height(90.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color0F)
                    .border(1.dp, Prism.HairlineBorder, RoundedCornerShape(12.dp))
                    .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                bitmap?.let {
                    Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(0x99000000)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.PlayArrow, null, tint = Prism.TextPrimary) }
                Text(
                    formatDuration(item.durationMs),
                    color = Prism.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(androidx.compose.ui.graphics.Color(0xB3000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.name.removeSuffix(".mp4"), color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2)
                Text(Formatter.formatShortFileSize(context, item.sizeBytes), color = Prism.TextSecondary, fontSize = 12.sp)
                Text(date, color = Prism.TextSecondary, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Prism.HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable(onClick = onShare)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Share, null, tint = Prism.TextPrimary, modifier = Modifier.size(15.dp))
                        Text(TgkI18n.t("Share", "Bhejo"), color = Prism.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box {
                        Icon(
                            Icons.Filled.MoreVert, null, tint = Prism.TextSecondary,
                            modifier = Modifier.size(28.dp).clip(CircleShape).clickable { menu = true }.padding(3.dp),
                        )
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(TgkI18n.t("Play", "Chalao")) }, onClick = { menu = false; onPlay() })
                            DropdownMenuItem(text = { Text(TgkI18n.t("Delete", "Hatao"), color = Prism.BroadcastCrimson) }, onClick = { menu = false; onDelete() })
                        }
                    }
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
