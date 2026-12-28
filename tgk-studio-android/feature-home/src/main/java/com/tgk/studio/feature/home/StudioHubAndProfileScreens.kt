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
import com.tgk.studio.core.ui.components.PrismGlassCard
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.ui.components.PrismPillChip
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.platform.PastBroadcast
import com.tgk.studio.domain.platform.PlatformAdapterRegistry
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        StudioTile("Overlays", "Text, image, GIF, Web link", icons.Layers, androidx.compose.ui.graphics.Color(0xFF00ACC1), TgkRoute.Overlays),
        StudioTile("Audio", state.activeMicName, icons.GraphicEq, androidx.compose.ui.graphics.Color(0xFF43A047), TgkRoute.Audio),
        StudioTile("Video", "Camera aur encoder", icons.CameraAlt, androidx.compose.ui.graphics.Color(0xFFFB8C00), TgkRoute.Video),
        StudioTile("Chat", "YouTube / Facebook chat", icons.Forum, androidx.compose.ui.graphics.Color(0xFF1E88E5), TgkRoute.Chat),
        StudioTile("Multi-stream", "Stream key se outputs", icons.Hub, androidx.compose.ui.graphics.Color(0xFF8E24AA), TgkRoute.Multistream),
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

/** One row source for the Profile: connected channel + its finished lives (YouTube Data API, newest first). */
data class ProfileHistoryUiState(
    val loading: Boolean = true,
    val channelName: String? = null,
    val platformLabel: String = "YouTube",
    val history: List<PastBroadcast> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class ProfileHistoryViewModel @Inject constructor(
    private val registry: PlatformAdapterRegistry,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileHistoryUiState())
    val state: StateFlow<ProfileHistoryUiState> = _state

    init { refresh() }

    fun refresh() {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            val adapter = (registry.requireAdapter(DestinationPlatform.YOUTUBE) as? TgkResult.Success)?.data
            val accounts = (adapter?.listAuthorizedAccounts() as? TgkResult.Success)?.data.orEmpty()
            if (adapter == null || accounts.isEmpty()) {
                _state.value = ProfileHistoryUiState(loading = false)
                return@launch
            }
            val all = ArrayList<PastBroadcast>()
            var firstError: String? = null
            for (acc in accounts) {
                when (val res = adapter.listPastBroadcasts(acc.accountId, 50)) {
                    is TgkResult.Success -> all += res.data
                    is TgkResult.Failure -> if (firstError == null) firstError = res.error.userMessage
                }
            }
            _state.value = ProfileHistoryUiState(
                loading = false,
                channelName = accounts.first().displayName,
                history = all.sortedByDescending { it.startedAtEpochMs },
                error = if (all.isEmpty()) firstError else null,
            )
        }
    }
}

/** Byte-capped thumbnail cache (8 MB max) so broadcast history never bloats RAM during heavy gaming. */
private val thumbCache = object : android.util.LruCache<String, android.graphics.Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount
}

/** Tiny dependency-free image loader for the history thumbnails (YouTube serves small JPEGs). */
@Composable
private fun RemoteThumb(url: String?, modifier: Modifier) {
    var bmp by remember(url) { mutableStateOf(url?.let { thumbCache.get(it) }) }
    LaunchedEffect(url) {
        if (url != null && bmp == null) {
            bmp = withContext(Dispatchers.IO) {
                runCatching {
                    java.net.URL(url).openStream().use { android.graphics.BitmapFactory.decodeStream(it) }
                }.getOrNull()?.also { thumbCache.put(url, it) }
            }
        }
    }
    Box(modifier = modifier.background(Prism.GraphiteCard), contentAlignment = Alignment.Center) {
        bmp?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun formatDuration(startMs: Long, endMs: Long?): String? {
    if (endMs == null || endMs <= startMs) return null
    val total = (endMs - startMs) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

private fun formatDate(ms: Long): String =
    java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))

/**
 * Profile (Prism style): channel header, quick links, then "Broadcast history" with every finished live.
 */
@Composable
fun ProfileHubScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
    viewModel: ProfileHistoryViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val horizontalPadding = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp
    val ctx = LocalContext.current

    fun open(url: String?) {
        if (url == null) return
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Prism.ObsidianBg)
            .padding(horizontal = horizontalPadding),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = { onNavigate(TgkRoute.Home) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Prism.TextPrimary)
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Prism.GraphiteCard)
                        .border(1.dp, Prism.HairlineBorder, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = (ui.channelName?.firstOrNull() ?: 'T').uppercase(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Prism.NeonLime,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = ui.channelName ?: TgkI18n.t("Not logged in", "Login nahi hai"),
                            style = MaterialTheme.typography.headlineSmall,
                            color = Prism.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        IconButton(onClick = { onNavigate(TgkRoute.Settings) }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Prism.TextSecondary)
                        }
                    }
                    Text(
                        text = if (ui.channelName != null) ui.platformLabel else TgkI18n.t("Log in from Settings to see your history", "History dekhne ke liye Settings se login karo"),
                        style = MaterialTheme.typography.bodySmall,
                        color = Prism.TextSecondary,
                    )
                    Spacer(Modifier.height(6.dp))
                    com.tgk.studio.core.ui.components.MadeInIndiaPill()
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrismPillChip(label = TgkI18n.t("Settings", "Settings"), selected = false, onClick = { onNavigate(TgkRoute.Settings) })
                PrismPillChip(label = TgkI18n.t("Creator Hub", "Creator Hub"), selected = false, onClick = { onNavigate(TgkRoute.CreatorHub) })
                PrismPillChip(label = TgkI18n.t("Analytics", "Analytics"), selected = false, onClick = { onNavigate(TgkRoute.Analytics) })
                PrismPillChip(label = TgkI18n.t("Multi-stream", "Multi-stream"), selected = false, onClick = { onNavigate(TgkRoute.Multistream) })
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    TgkI18n.t("Broadcast history", "Live history"),
                    style = MaterialTheme.typography.titleLarge,
                    color = Prism.TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "${ui.history.size}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Prism.TextSecondary,
                )
            }
        }

        if (ui.loading) {
            item {
                Text(TgkI18n.t("Loading…", "Load ho raha hai…"), color = Prism.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            }
        } else if (ui.history.isEmpty()) {
            item {
                PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (ui.error != null) TgkI18n.t("Could not load history", "History load nahi hui")
                            else TgkI18n.t("No finished lives yet", "Abhi koi purani live nahi"),
                            style = MaterialTheme.typography.titleSmall,
                            color = Prism.TextPrimary,
                        )
                        Text(
                            text = ui.error ?: TgkI18n.t("Your finished YouTube lives will show up here.", "Aapki khatam hui YouTube lives yahan dikhengi."),
                            style = MaterialTheme.typography.bodySmall,
                            color = Prism.TextSecondary,
                        )
                        if (ui.error != null) {
                            PrismPillChip(label = TgkI18n.t("Try again", "Dobara try"), selected = true, onClick = viewModel::refresh)
                        }
                    }
                }
            }
        } else {
            itemsIndexed(ui.history, key = { _, b -> b.broadcastId }) { index, b ->
                if (index == 0) {
                    HistoryFeaturedCard(b, onOpen = { open(b.watchUrl) }, onCopy = { copyLink(ctx, b.watchUrl) })
                } else {
                    HistoryRow(b, onOpen = { open(b.watchUrl) }, onCopy = { copyLink(ctx, b.watchUrl) })
                }
            }
        }
    }
}

private fun copyLink(ctx: Context, url: String?) {
    if (url == null) return
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("TGK live link", url))
}

@Composable
private fun HistoryMenu(onOpen: () -> Unit, onCopy: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Prism.TextSecondary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(TgkI18n.t("Open on YouTube", "YouTube pe kholo")) },
                onClick = { open = false; onOpen() },
            )
            DropdownMenuItem(
                text = { Text(TgkI18n.t("Copy link", "Link copy karo")) },
                onClick = { open = false; onCopy() },
            )
        }
    }
}

@Composable
private fun HistoryFeaturedCard(b: PastBroadcast, onOpen: () -> Unit, onCopy: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp))) {
            RemoteThumb(b.thumbnailUrl, Modifier.fillMaxSize())
            formatDuration(b.startedAtEpochMs, b.endedAtEpochMs)?.let { d -> DurationChip(d, Modifier.align(Alignment.BottomEnd).padding(8.dp)) }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(b.title, style = MaterialTheme.typography.titleMedium, color = Prism.TextPrimary, maxLines = 2)
                Text(
                    "YouTube  ·  ${formatDate(b.startedAtEpochMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Prism.TextSecondary,
                )
            }
            HistoryMenu(onOpen, onCopy)
        }
    }
}

@Composable
private fun HistoryRow(b: PastBroadcast, onOpen: () -> Unit, onCopy: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.width(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            RemoteThumb(b.thumbnailUrl, Modifier.fillMaxSize())
            formatDuration(b.startedAtEpochMs, b.endedAtEpochMs)?.let { d -> DurationChip(d, Modifier.align(Alignment.BottomEnd).padding(4.dp)) }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(b.title, style = MaterialTheme.typography.titleSmall, color = Prism.TextPrimary, maxLines = 3)
            Spacer(Modifier.height(4.dp))
            Text(
                "YouTube  ·  ${formatDate(b.startedAtEpochMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = Prism.TextSecondary,
            )
        }
        HistoryMenu(onOpen, onCopy)
    }
}

@Composable
private fun DurationChip(text: String, modifier: Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xCC000000))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
