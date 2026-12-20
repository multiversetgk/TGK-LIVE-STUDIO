package com.tgk.studio.feature.settings.navigation

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.tgk.studio.core.i18n.TgkLanguage
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPillChip
import com.tgk.studio.core.ui.components.PrismToggleSwitch
import com.tgk.studio.core.ui.settings.TgkSettings
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.feature.settings.accounts.AccountsSection
import com.tgk.studio.feature.settings.overlay.OverlaySettingsSection

/** The PROFILE tab and the Settings route both open the same login + settings screen. */
fun NavGraphBuilder.settingsScreen(layoutMode: StudioLayoutMode, onNavigate: (TgkRoute) -> Unit = {}) {
    composable<TgkRoute.Profile> {
        SettingsScreen(layoutMode = layoutMode, onNavigate = onNavigate)
    }
    composable<TgkRoute.Settings> {
        SettingsScreen(layoutMode = layoutMode, onNavigate = onNavigate)
    }
}

@Composable
fun SettingsScreen(layoutMode: StudioLayoutMode, onNavigate: (TgkRoute) -> Unit = {}) {
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Prism.ObsidianBg)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = TgkI18n.t("Settings", "Settings"),
                style = MaterialTheme.typography.headlineMedium,
                color = Prism.TextPrimary,
                fontWeight = FontWeight.Bold,
            )
        }

        item { AccountsSection() }

        item {
            val ctx = LocalContext.current
            val lang by TgkI18n.language.collectAsState()
            PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(TgkI18n.t("Language", "Bhasha (Language)"), style = MaterialTheme.typography.titleSmall, color = Prism.TextPrimary)
                    Text(
                        TgkI18n.t("Choose the app language. Hinglish = Hindi written in English letters.", "App ki bhasha chuno. Hinglish = Hindi English akshar me."),
                        style = MaterialTheme.typography.bodySmall,
                        color = Prism.TextSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TgkLanguage.entries.forEach { option ->
                            val selected = option == lang
                            PrismPillChip(
                                label = option.label,
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        TgkSettings.setLanguage(ctx, option)
                                        var c: Context? = ctx
                                        while (c is ContextWrapper && c !is Activity) c = c.baseContext
                                        (c as? Activity)?.recreate()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        item { SettingsSectionLabel(TgkI18n.t("LIVE", "LIVE")) }
        item {
            val ctx = LocalContext.current
            var reconnect by remember { mutableStateOf(TgkSettings.autoReconnect(ctx)) }
            var confirm by remember { mutableStateOf(TgkSettings.confirmStop(ctx)) }
            var awake by remember { mutableStateOf(TgkSettings.keepScreenOn(ctx)) }
            var chatOnGame by remember { mutableStateOf(TgkSettings.chatOnGame(ctx)) }
            var entireScreen by remember { mutableStateOf(TgkSettings.captureEntireScreen(ctx)) }
            PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SettingsSwitchRow(
                        TgkI18n.t("Auto reconnect", "Auto reconnect"),
                        TgkI18n.t("If the net drops, a login live reconnects by itself (applies from the next live)", "Net ruke to login se live apne aap dobara judti hai (agli live se lagega)"),
                        reconnect,
                    ) { reconnect = it; TgkSettings.setAutoReconnect(ctx, it) }
                    SettingsSwitchRow(
                        TgkI18n.t("Ask before ending", "Band karne se pehle poochho"),
                        TgkI18n.t("Asks \"End the live?\" when you tap End", "End dabane par \"Live band karein?\" puchta hai"),
                        confirm,
                    ) { confirm = it; TgkSettings.setConfirmStop(ctx, it) }
                    SettingsSwitchRow(
                        TgkI18n.t("Capture entire screen", "Poori screen capture"),
                        TgkI18n.t("Off (Prism style): Android asks \"Share one app\" and you pick your game or emulator there. On: the whole phone screen goes live and TGK opens the game you chose", "Off (Prism jaisa): Android \"Share one app\" puchta hai aur wahin apna game ya emulator chunte ho. On: poori phone screen live hoti hai aur TGK chuna hua game khol deta hai"),
                        entireScreen,
                    ) { entireScreen = it; TgkSettings.setCaptureEntireScreen(ctx, it) }
                    SettingsSwitchRow(
                        TgkI18n.t("Keep screen on", "Screen on rakho"),
                        TgkI18n.t("The phone screen stays on while the Live tab is open", "Live tab khula ho to phone ki screen band nahi hoti"),
                        awake,
                    ) { awake = it; TgkSettings.setKeepScreenOn(ctx, it) }
                    SettingsSwitchRow(
                        TgkI18n.t("Show chat over the game", "Game par chat dikhao"),
                        TgkI18n.t("Viewers' chat shows faintly over the game during live (needs the floating panel permission). With Entire screen capture it also appears in the stream; with Single app capture it does not", "Live me viewers ki chat game ke upar halki si dikhti hai (floating panel wali permission chahiye). Poori screen capture me ye stream me bhi dikhegi, Single app capture me nahi"),
                        chatOnGame,
                    ) { chatOnGame = it; TgkSettings.setChatOnGame(ctx, it) }
                }
            }
        }

        item { SettingsSectionLabel(TgkI18n.t("GAME PANEL", "GAME PANEL")) }
        item { OverlaySettingsSection() }

        item { SettingsSectionLabel(TgkI18n.t("MORE", "AUR")) }
        listOf(
            Triple(TgkI18n.t("Creator Hub", "Creator Hub"), TgkI18n.t("Templates, overlays and creator tools", "Templates, overlays aur creator tools"), TgkRoute.CreatorHub),
            Triple(TgkI18n.t("Analytics", "Analytics"), TgkI18n.t("Bitrate, dropped frames, battery", "Bitrate, dropped frames, battery"), TgkRoute.Analytics),
            Triple(TgkI18n.t("Multi-stream (stream key)", "Multi-stream (stream key se)"), TgkI18n.t("Custom RTMP or manual stream key outputs", "Custom RTMP ya manual stream key destinations"), TgkRoute.Multistream),
        ).forEach { (title, subtitle, route) ->
            item {
                PrismGlassCard(modifier = Modifier.fillMaxWidth().clickable { onNavigate(route) }) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, color = Prism.TextPrimary)
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Prism.TextSecondary)
                        }
                        Text("›", color = Prism.NeonLime, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }

        item { SettingsSectionLabel(TgkI18n.t("FEEDBACK & SUPPORT", "FEEDBACK & SUPPORT")) }
        item {
            val ctx = LocalContext.current
            fun open(url: String) {
                runCatching {
                    ctx.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
            PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        TgkI18n.t(
                            "Found a bug or need help? Report it on Instagram. Live support and challenges are on YouTube.",
                            "Koi dikkat ya bug mila? Instagram pe report karo. Live support aur challenge YouTube pe hote hain.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Prism.TextSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrismPillChip(label = TgkI18n.t("Report on Instagram", "Instagram pe report"), selected = true, onClick = { open("https://www.instagram.com/tgk_live_yt") })
                        PrismPillChip(label = TgkI18n.t("Live support (YouTube)", "Live support (YouTube)"), selected = false, onClick = { open("https://www.youtube.com/@tgkretrolive") })
                    }
                }
            }
        }

        item { SettingsSectionLabel(TgkI18n.t("ABOUT", "ABOUT")) }
        item {
            PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("TGK Live Studio", style = MaterialTheme.typography.titleSmall, color = Prism.TextPrimary)
                    Text(
                        TgkI18n.t("Stream keys and login tokens stay encrypted in this phone's secure storage only and never appear in logs.", "Stream keys aur login tokens sirf is phone ke secure storage me encrypted rehte hain, logs me kabhi nahi aate."),
                        style = MaterialTheme.typography.bodySmall,
                        color = Prism.TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = Prism.TextSecondary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
private fun SettingsSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Prism.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Prism.TextSecondary)
        }
        PrismToggleSwitch(checked = checked, onCheckedChange = onChange)
    }
}
