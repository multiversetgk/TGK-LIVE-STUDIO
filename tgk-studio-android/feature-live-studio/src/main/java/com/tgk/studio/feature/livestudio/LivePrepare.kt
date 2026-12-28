package com.tgk.studio.feature.livestudio

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.components.PrismToggleSwitch
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.platform.BroadcastPrivacy
import com.tgk.studio.domain.streaming.VideoSourceKind

/**
 * Page behind "Ready" (Prism style): the picture, one card per chosen channel (name, title, quality, "My channels"),
 * a big lime "Go Live" and "Cancel". Tapping a card opens that channel's stream settings.
 * The old full panel (stream-key outputs, game box, recording...) is still one tap away under "More options".
 */
@Composable
internal fun LivePrepare(
    state: LiveStudioUiState,
    viewModel: LiveStudioViewModel,
    onCancel: () -> Unit,
    onMoreOptions: () -> Unit,
    onNavigate: (TgkRoute) -> Unit,
    onPickThumbnail: () -> Unit,
) {
    val acct by viewModel.accountLiveState.collectAsStateWithLifecycle()
    val form by viewModel.liveForm.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshLiveAccounts() }

    var showChannels by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var qualityMenu by remember { mutableStateOf(false) }

    val chosen = acct.accounts.filter { it.formKey() in form.selectedKeys }
    val isScreen = state.controls.selectedVideoSource == VideoSourceKind.SCREEN_CAPTURE
    val mixedPerChannel = chosen.size > 1 && !form.portraitOnly && chosen.any { it.formKey() in form.portraitKeys }
    val ratioLabel = when {
        form.portraitOnly -> "9:16"
        mixedPerChannel -> if (chosen.all { it.formKey() in form.portraitKeys }) "9:16" else "16:9 + 9:16"
        form.alsoVertical -> "16:9 + 9:16"
        else -> "16:9"
    }
    val qualityLabel = "${minOf(state.controls.resolution.width, state.controls.resolution.height)}p" +
        if (state.controls.fps >= 60) "60" else ""

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // Subtle Indian creator studio header strip
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "TGK STUDIO",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
                com.tgk.studio.core.ui.components.TricolorStrip(modifier = Modifier.width(64.dp), heightDp = 2)
            }
            com.tgk.studio.core.ui.components.MadeInIndiaPill()
        }
        LaunchedEffect(state.controls.statusNotice) {
            if (state.controls.statusNotice != null) {
                kotlinx.coroutines.delay(6_000)
                viewModel.dismissNotice()
            }
        }
        state.controls.statusNotice?.let { notice ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF2A2412))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(notice, style = MaterialTheme.typography.bodySmall, color = Color.White, modifier = Modifier.weight(1f))
                Text(
                    "OK",
                    color = Prism.NeonLime,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = viewModel::dismissNotice).padding(8.dp),
                )
            }
        }

        // Picture + facts
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box {
                    Box(
                        modifier = Modifier
                            .then(if (form.portraitOnly) Modifier.height(150.dp).aspectRatio(9f / 16f) else Modifier.width(150.dp).aspectRatio(16f / 9f))
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0E1A33))
                            .border(2.dp, Color(0xFFE8E8E8), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Text(ratioLabel, color = Color(0xFFCFD8F0), style = MaterialTheme.typography.bodyMedium) }
                }
                Text("Video aspect ratio: $ratioLabel", style = MaterialTheme.typography.labelMedium, color = Prism.TextSecondary)
                val entireScreen = com.tgk.studio.core.ui.settings.TgkSettings.captureEntireScreen(androidx.compose.ui.platform.LocalContext.current)
                if (isScreen && !entireScreen) {
                    Text(
                        text = TgkI18n.t(
                            "Tap Go Live, then choose \"Share one app\" and pick your game or emulator",
                            "Go Live dabao, phir \"Share one app\" chuno aur apna game ya emulator select karo",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = Prism.TextSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                } else if (isScreen) {
                    val game = state.controls.selectedGame
                    Text(
                        text = game?.let { TgkI18n.t("Game: ${it.label}", "Game: ${it.label}") }
                            ?: if (state.controls.skipGamePick) TgkI18n.t("Whole screen goes live", "Poori screen live hogi")
                            else TgkI18n.t("No game selected", "Game select nahi hai"),
                        style = MaterialTheme.typography.labelMedium,
                        color = Prism.TextSecondary,
                    )
                    Text(
                        text = if (game == null) TgkI18n.t("Choose game", "Game chuno") else TgkI18n.t("Change game", "Game badlo"),
                        style = MaterialTheme.typography.labelLarge,
                        color = Prism.NeonLime,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { viewModel.openGamePicker() }.padding(8.dp),
                    )
                }
            }
        }

        // Channel cards
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 250.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (acct.accounts.isEmpty() && !acct.loaded) {
                PrepareCard(onClick = {}) {
                    Text(
                        TgkI18n.t("Loading your channels…", "Aapke channels load ho rahe hain…"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Prism.TextSecondary,
                    )
                }
            } else if (acct.accounts.isEmpty()) {
                PrepareCard(onClick = { onNavigate(TgkRoute.Settings) }) {
                    Text(
                        TgkI18n.t("No channel connected", "Koi channel connected nahi"),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        TgkI18n.t("Log in with Google or Facebook in Settings > Accounts.", "Settings > Accounts me Google ya Facebook se login karo."),
                        style = MaterialTheme.typography.bodySmall,
                        color = Prism.TextSecondary,
                    )
                }
            } else if (chosen.isEmpty()) {
                PrepareCard(onClick = { showChannels = true }) {
                    Text(
                        TgkI18n.t("Choose where to go live", "Kahan live jaana hai chuno"),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        TgkI18n.t("Tap to pick your YouTube channel / Facebook page.", "Tap karke YouTube channel / Facebook page chuno."),
                        style = MaterialTheme.typography.bodySmall,
                        color = Prism.TextSecondary,
                    )
                }
            } else {
                chosen.forEach { a ->
                    PrepareCard(onClick = { showSettings = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val isYt = a.platform == DestinationPlatform.YOUTUBE
                            Box(modifier = Modifier.size(46.dp)) {
                                Box(
                                    modifier = Modifier.size(42.dp).clip(CircleShape).background(Prism.GraphiteCard),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        a.name.firstOrNull()?.uppercase() ?: "T",
                                        color = Prism.NeonLime,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(if (isYt) Color(0xFFE62117) else Color(0xFF1877F2)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(if (isYt) "▶" else "f", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(a.name, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(
                                    form.title.ifBlank { "Live streaming of ${a.name}" },
                                    color = Color(0xFFE0E0E0),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                )
                                Text(
                                    "${privacyLabel(form.privacy)} · " + if (form.madeForKids) "Made for kids" else "Not for kids",
                                    color = Prism.TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (chosen.size > 1 && !form.portraitOnly) {
                                val vertical = a.formKey() in form.portraitKeys
                                Text(
                                    if (vertical) "9:16" else "16:9",
                                    color = Prism.NeonLime,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .border(1.dp, Prism.NeonLime, RoundedCornerShape(50))
                                        .clickable { viewModel.toggleChannelPortrait(a) }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                )
                            }
                            Box {
                                Text(
                                    "$qualityLabel ›",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { qualityMenu = true }.padding(vertical = 6.dp),
                                )
                                DropdownMenu(expanded = qualityMenu, onDismissRequest = { qualityMenu = false }) {
                                    QualityPreset.entries.forEach { preset ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(preset.label + if (preset == viewModel.recommendedPreset) " *" else "")
                                                    Text(preset.hint, style = MaterialTheme.typography.labelSmall, color = Prism.TextSecondary)
                                                }
                                            },
                                            onClick = { qualityMenu = false; viewModel.applyQualityPreset(preset) },
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                TgkI18n.t("My channels", "Mere channels"),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFF3A3A3A))
                                    .clickable { showChannels = true }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                val c = state.controls
                if (chosen.size >= 2 && minOf(c.resolution.width, c.resolution.height) >= 1080 &&
                    (c.bitrateKbps > QualityPreset.SAFE_1080P30.bitrateKbps || c.fps > QualityPreset.SAFE_1080P30.fps)
                ) {
                    PrepareCard(onClick = { viewModel.applyQualityPreset(QualityPreset.SAFE_1080P30) }) {
                        Text(
                            TgkI18n.t(
                                "${chosen.size} channels at 1080p: upload is ${chosen.size} x ${c.bitrateKbps / 1000.0} Mbps.",
                                "${chosen.size} channels 1080p par: upload ${chosen.size} x ${c.bitrateKbps / 1000.0} Mbps lagega.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                        )
                        Text(
                            TgkI18n.t(
                                "Tap for 1080p Safe (30 fps, 4.5 Mbps): stays sharp, fewer drops and less heat.",
                                "1080p Safe ke liye tap karo (30 fps, 4.5 Mbps): sharp rehta hai, drop aur garmi kam.",
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Prism.NeonLime,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                val ram by viewModel.ramInfo.collectAsStateWithLifecycle()
                val focusNote by viewModel.focusNote.collectAsStateWithLifecycle()
                val shizuku by viewModel.shizukuState.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) {
                    while (true) {
                        viewModel.refreshRam()
                        viewModel.refreshShizuku()
                        kotlinx.coroutines.delay(4_000L)
                    }
                }
                val lowRam = (ram?.freeMb ?: 9999L) < 1800L
                val freeGb = ram?.let { String.format(java.util.Locale.US, "%.1f", it.freeMb / 1024.0) } ?: "…"
                val totalGb = ram?.let { String.format(java.util.Locale.US, "%.1f", it.totalMb / 1024.0) } ?: "…"
                val shizukuLabel = when (shizuku) {
                    ShizukuCleaner.State.READY -> TgkI18n.t("Shizuku ON", "Shizuku ON")
                    ShizukuCleaner.State.NEED_PERMISSION -> TgkI18n.t("Allow Shizuku", "Shizuku allow")
                    ShizukuCleaner.State.NOT_RUNNING -> TgkI18n.t("Setup Shizuku", "Shizuku chalu karo")
                }
                PrepareCard(
                    onClick = when (shizuku) {
                        ShizukuCleaner.State.READY -> viewModel::cleanRamNow
                        ShizukuCleaner.State.NEED_PERMISSION -> viewModel::requestShizukuPermission
                        ShizukuCleaner.State.NOT_RUNNING -> viewModel::cleanRamNow
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                TgkI18n.t(
                                    "RAM: $freeGb / $totalGb GB free",
                                    "RAM: $freeGb / $totalGb GB free",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (lowRam) Color(0xFFFF6B6B) else Color.White,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                (if (lowRam) TgkI18n.t("Low RAM — tap to clear apps.", "RAM kam hai — tap karke apps band karo.")
                                else TgkI18n.t("Tap to clear background apps.", "Tap karke background apps band karo.")) +
                                    (focusNote?.let { " $it" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFB8B8B8),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            shizukuLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (shizuku == ShizukuCleaner.State.READY) Color.Black else Prism.NeonLime,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (shizuku == ShizukuCleaner.State.READY) Prism.NeonLime else Color(0xFF2F333C))
                                .clickable {
                                    when (shizuku) {
                                        ShizukuCleaner.State.READY -> viewModel.cleanRamNow()
                                        ShizukuCleaner.State.NEED_PERMISSION -> viewModel.requestShizukuPermission()
                                        ShizukuCleaner.State.NOT_RUNNING -> viewModel.openShizukuApp()
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // 1-tap Performance Mode (Game-Safe / Balanced / HD) + Ultra-Low Latency mode selector
        val shortH = minOf(state.controls.resolution.width, state.controls.resolution.height)
        val latencyMode = when {
            form.lowLatency && !form.dvr -> 0 // Ultra-Low ~1.5s
            form.lowLatency -> 1 // Low ~4s
            else -> 2 // Normal
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple(TgkI18n.t("Game-Safe", "Game-Safe"), QualityPreset.LIGHT_540P30, shortH <= 540),
                    Triple(TgkI18n.t("Balanced", "Balanced"), QualityPreset.MID_720P30, shortH == 720 && state.controls.fps <= 30),
                    Triple(TgkI18n.t("HD 1080p", "HD 1080p"), QualityPreset.HD_1080P30, shortH >= 1080),
                ).forEach { (label, preset, selected) ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) Prism.NeonLime else Color(0xFF1A1F2B))
                            .border(1.dp, if (selected) Prism.NeonLime else Prism.HairlineBorder, RoundedCornerShape(12.dp))
                            .clickable { viewModel.applyQualityPreset(preset) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            color = if (selected) Color.Black else Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF141926))
                    .border(1.dp, if (latencyMode == 0) Prism.PrismCyan.copy(alpha = 0.6f) else Prism.HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    Triple("Ultra-Low ~1.5s", 0, true to false),
                    Triple("Low ~4s", 1, true to true),
                    Triple("Normal", 2, false to true),
                ).forEach { (label, idx, flags) ->
                    val sel = latencyMode == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Prism.PrismCyan else Color.Transparent)
                            .clickable {
                                viewModel.setLiveLowLatency(flags.first)
                                viewModel.setLiveDvr(flags.second)
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            color = if (sel) Color(0xFF071018) else Prism.TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Button(
            onClick = viewModel::goLiveWithAccounts,
            enabled = !acct.working && acct.accounts.isNotEmpty(),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = Prism.NeonLime, contentColor = Color.Black),
            modifier = Modifier.align(Alignment.CenterHorizontally).width(240.dp).height(56.dp),
        ) {
            Text(
                if (acct.working) TgkI18n.t("Creating…", "Ban raha hai…") else "Go Live",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Text(
                TgkI18n.t("Cancel", "Cancel"),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.clickable(onClick = onCancel).padding(12.dp),
            )
            Text(
                TgkI18n.t("More options", "Aur options"),
                color = Prism.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.clickable(onClick = onMoreOptions).padding(12.dp),
            )
        }
    }

    if (showChannels) {
        MyChannelsSheet(
            accounts = acct.accounts,
            selectedKeys = form.selectedKeys,
            locked = acct.sessions.isNotEmpty(),
            onToggle = viewModel::toggleLiveAccount,
            onAddPlatform = { showChannels = false; onNavigate(TgkRoute.Settings) },
            onCustomRtmp = { showChannels = false; onNavigate(TgkRoute.Multistream) },
            onDismiss = { showChannels = false },
        )
    }
    if (showSettings) {
        ChannelSettingsSheet(
            form = form,
            platformLabel = chosen.firstOrNull()?.let { if (it.platform == DestinationPlatform.YOUTUBE) "YouTube" else "Facebook" } ?: "Live",
            viewModel = viewModel,
            onPickThumbnail = onPickThumbnail,
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun MyChannelsSheet(
    accounts: List<LiveAccountOption>,
    selectedKeys: Set<String>,
    locked: Boolean,
    onToggle: (LiveAccountOption) -> Unit,
    onAddPlatform: () -> Unit,
    onCustomRtmp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedCount = accounts.count { it.formKey() in selectedKeys }
    var showGrid by remember { mutableStateOf(false) }
    if (showGrid) {
        AddPlatformsSheet(
            connected = accounts.map { it.platform }.toSet(),
            onLogin = onAddPlatform,
            onStreamKey = onCustomRtmp,
            onDismiss = { showGrid = false },
        )
        return
    }
    SheetScaffold(TgkI18n.t("My channels", "Mere channels"), onDismiss) {
        Text(TgkI18n.t("Add platforms", "Platform jodo"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            accounts.map { it.platform }.distinct().forEach { platform ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PlatformBadge(platform, 56.dp)
                    Text(if (platform == DestinationPlatform.YOUTUBE) "YouTube" else "Facebook", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    Text(TgkI18n.t("Connected", "Juda hua"), style = MaterialTheme.typography.labelSmall, color = Prism.TextSecondary)
                }
            }
            Box(
                modifier = Modifier.size(56.dp).clip(CircleShape).background(Color(0xFF3A3A3A)).clickable { showGrid = true },
                contentAlignment = Alignment.Center,
            ) { Text("+", color = Color.White, style = MaterialTheme.typography.headlineSmall) }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(TgkI18n.t("My channels", "Mere channels"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                "Multistream  " + if (selectedCount > 1) "ON" else "OFF",
                style = MaterialTheme.typography.labelMedium,
                color = if (selectedCount > 1) Prism.NeonLime else Prism.TextSecondary,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (accounts.isEmpty()) {
            Text(
                TgkI18n.t("No channel yet. Tap + to log in.", "Abhi koi channel nahi. + dabake login karo."),
                style = MaterialTheme.typography.bodySmall,
                color = Prism.TextSecondary,
            )
        }
        accounts.forEach { a ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2A2A2A))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PlatformBadge(a.platform, 40.dp)
                Text(a.name, color = Color.White, style = MaterialTheme.typography.bodyLarge, maxLines = 1, modifier = Modifier.weight(1f))
                PrismToggleSwitch(checked = a.formKey() in selectedKeys, onCheckedChange = { if (!locked) onToggle(a) })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("RTMP", style = MaterialTheme.typography.labelLarge, color = Prism.TextSecondary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF2A2A2A))
                .clickable(onClick = onCustomRtmp)
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Custom RTMP", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                Text(
                    TgkI18n.t("Stream-key outputs live in Multi-stream", "Stream-key wale outputs Multi-stream me hain"),
                    color = Prism.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text("›", color = Prism.TextSecondary, style = MaterialTheme.typography.titleLarge)
        }
    }
}

private data class PlatformTile(val label: String, val glyph: String, val color: Color, val platform: DestinationPlatform?, val viaLogin: Boolean)

@Composable
private fun AddPlatformsSheet(
    connected: Set<DestinationPlatform>,
    onLogin: () -> Unit,
    onStreamKey: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tiles = listOf(
        PlatformTile("Facebook", "f", Color(0xFF1877F2), DestinationPlatform.FACEBOOK_LIVE, true),
        PlatformTile("YouTube", "▶", Color(0xFFE62117), DestinationPlatform.YOUTUBE, true),
        PlatformTile("Twitch", "T", Color(0xFF9146FF), null, false),
        PlatformTile("Kick", "K", Color(0xFF53FC18), null, false),
        PlatformTile("Instagram", "I", Color(0xFFE1306C), null, false),
        PlatformTile("Custom RTMP", "+", Color(0xFF6A6A6A), null, false),
    )
    SheetScaffold(TgkI18n.t("Add platforms", "Platform jodo"), onDismiss) {
        Text(
            TgkI18n.t("Broadcast through TGK Live by connecting a platform.", "Platform jodke TGK Live se broadcast karo."),
            style = MaterialTheme.typography.bodySmall,
            color = Prism.TextSecondary,
        )
        Spacer(Modifier.height(12.dp))
        tiles.chunked(3).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    val isConnected = t.platform != null && t.platform in connected
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF2A2A2A))
                            .clickable { if (t.viaLogin) onLogin() else if (!isConnected) onStreamKey() }
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier.size(38.dp).clip(CircleShape).background(t.color),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(t.glyph, color = if (t.label == "Kick") Color.Black else Color.White, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (isConnected && t.viaLogin) TgkI18n.t("Connected · add another", "Juda hua · aur jodo")
                            else if (isConnected) TgkI18n.t("Connected", "Juda hua") else t.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isConnected) Prism.NeonLime else Color.White,
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            TgkI18n.t(
                "YouTube and Facebook: log in (no stream key). Twitch, Kick, Instagram and custom: add the stream key in Multi-stream.",
                "YouTube aur Facebook: login karo (stream key nahi). Twitch, Kick, Instagram aur custom: Multi-stream me stream key daalo.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = Prism.TextSecondary,
        )
    }
}

private fun privacyLabel(p: BroadcastPrivacy): String = when (p) {
    BroadcastPrivacy.PUBLIC -> "Public"
    BroadcastPrivacy.UNLISTED -> "Unlisted"
    BroadcastPrivacy.PRIVATE -> "Private"
}

@Composable
private fun PrepareCard(onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF242424))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) { content() }
}

@Composable
private fun ChannelSettingsSheet(
    form: GoLiveForm,
    platformLabel: String,
    viewModel: LiveStudioViewModel,
    onPickThumbnail: () -> Unit,
    onDismiss: () -> Unit,
) {
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        focusedIndicatorColor = Prism.NeonLime,
        unfocusedIndicatorColor = Color(0xFF3A3A3A),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        cursorColor = Prism.NeonLime,
    )
    val thumb = remember(form.thumbnailPath) {
        form.thumbnailPath?.let { path ->
            runCatching {
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
                android.graphics.BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }
    SheetScaffold(platformLabel, onDismiss) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = form.title,
                onValueChange = viewModel::setLiveTitle,
                placeholder = { Text(TgkI18n.t("Live title (empty = TGK Live)", "Live ka title (khali = TGK Live)"), color = Prism.TextSecondary) },
                colors = fieldColors,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(110.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2B2B2B))
                    .clickable(onClick = onPickThumbnail),
                contentAlignment = Alignment.Center,
            ) {
                if (thumb != null) {
                    Image(bitmap = thumb, contentDescription = "Thumbnail", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(TgkI18n.t("Thumbnail", "Thumbnail"), color = Prism.TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (form.thumbnailPath != null) {
            Text(
                TgkI18n.t("Remove thumbnail", "Thumbnail hatao"),
                color = Prism.TextSecondary,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.clickable(onClick = viewModel::clearLiveThumbnail).padding(vertical = 8.dp),
            )
        }
        TextField(
            value = form.description,
            onValueChange = viewModel::setLiveDescription,
            placeholder = { Text(TgkI18n.t("Description (optional)", "Description (optional)"), color = Prism.TextSecondary) },
            colors = fieldColors,
            minLines = 1,
            maxLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text("Privacy", style = MaterialTheme.typography.labelLarge, color = Prism.TextSecondary)
        listOf(
            Triple(BroadcastPrivacy.PUBLIC, "Public", TgkI18n.t("Anyone can search for and view", "Koi bhi dhoondh ke dekh sakta hai")),
            Triple(BroadcastPrivacy.UNLISTED, "Unlisted", TgkI18n.t("Anyone with the link can view", "Sirf link wale dekh sakte hain")),
            Triple(BroadcastPrivacy.PRIVATE, "Private", TgkI18n.t("Only you can view", "Sirf aap dekh sakte ho")),
        ).forEach { (value, label, hint) ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { viewModel.setLivePrivacy(value) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(label, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                    Text(hint, color = Prism.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                RadioButton(
                    selected = form.privacy == value,
                    onClick = { viewModel.setLivePrivacy(value) },
                    colors = RadioButtonDefaults.colors(selectedColor = Prism.NeonLime, unselectedColor = Color(0xFF6A6A6A)),
                )
            }
        }
        SheetRow(TgkI18n.t("Made for kids", "Bachon ke liye"), TgkI18n.t("Audience: tell YouTube if the live is for kids", "Audience: YouTube ko batao live bachon ke liye hai ya nahi")) {
            PrismToggleSwitch(checked = form.madeForKids, onCheckedChange = viewModel::setLiveMadeForKids)
        }
        SheetRow("Enable DVR", TgkI18n.t("Viewers can rewind (OFF = ultra-low ~2–5s delay)", "Viewers live peeche kar sakte hain (OFF = ultra-low ~2–5s delay)")) {
            PrismToggleSwitch(checked = form.dvr, onCheckedChange = viewModel::setLiveDvr)
        }
        SheetRow(TgkI18n.t("Low-latency", "Low-latency"), TgkI18n.t("Faster chat & stream (turn DVR off for ultra-low)", "Tez stream & chat (ultra-low ke liye DVR band rakho)")) {
            PrismToggleSwitch(checked = form.lowLatency, onCheckedChange = viewModel::setLiveLowLatency)
        }
    }
}
