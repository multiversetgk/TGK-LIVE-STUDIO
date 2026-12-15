package com.tgk.studio.feature.settings.navigation

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.tgk.studio.core.ui.theme.TgkPalette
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
            .background(TgkPalette.Background)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val lang by TgkI18n.language.collectAsState()
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(TgkI18n.t("Language", "Bhasha (Language)"), style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                    Text(
                        TgkI18n.t("Choose the app language. Hinglish = Hindi written in English letters.", "App ki bhasha chuno. Hinglish = Hindi English akshar me."),
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )
                    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.tgk.studio.core.i18n.TgkLanguage.entries.forEach { option ->
                            val selected = option == lang
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    if (!selected) {
                                        com.tgk.studio.core.ui.settings.TgkSettings.setLanguage(ctx, option)
                                        var c: android.content.Context? = ctx
                                        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
                                        (c as? android.app.Activity)?.recreate()
                                    }
                                },
                                border = BorderStroke(1.dp, if (selected) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                            ) { Text(option.label, color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextSecondary) }
                        }
                    }
                }
            }
        }
        item { AccountsSection() }

        item {
            Text(
                "GAME PANEL",
                style = MaterialTheme.typography.labelMedium,
                color = TgkPalette.TextMuted,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        }
        item { OverlaySettingsSection() }

        item {
            Text(
                "LIVE",
                style = MaterialTheme.typography.labelMedium,
                color = TgkPalette.TextMuted,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        }
        item {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            var reconnect by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.tgk.studio.core.ui.settings.TgkSettings.autoReconnect(ctx)) }
            var confirm by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.tgk.studio.core.ui.settings.TgkSettings.confirmStop(ctx)) }
            var awake by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.tgk.studio.core.ui.settings.TgkSettings.keepScreenOn(ctx)) }
            var chatOnGame by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.tgk.studio.core.ui.settings.TgkSettings.chatOnGame(ctx)) }
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    @androidx.compose.runtime.Composable
                    fun switchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
                        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                            }
                            androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChange)
                        }
                    }
                    switchRow("Auto reconnect", TgkI18n.t("If the net drops, a login live reconnects by itself (applies from the next live)", "Net ruke to login se live apne aap dobara judti hai (agli live se lagega)"), reconnect) {
                        reconnect = it; com.tgk.studio.core.ui.settings.TgkSettings.setAutoReconnect(ctx, it)
                    }
                    switchRow("Band karne se pehle poochho", TgkI18n.t("Asks \"End the live?\" when you tap End", "End dabane par \"Live band karein?\" puchta hai"), confirm) {
                        confirm = it; com.tgk.studio.core.ui.settings.TgkSettings.setConfirmStop(ctx, it)
                    }
                    switchRow("Screen on rakho", TgkI18n.t("The phone screen stays on while the Live tab is open", "Live tab khula ho to phone ki screen band nahi hoti"), awake) {
                        awake = it; com.tgk.studio.core.ui.settings.TgkSettings.setKeepScreenOn(ctx, it)
                    }
                    switchRow(TgkI18n.t("Show chat over the game", "Game par chat dikhao"), TgkI18n.t("Viewers' chat shows faintly over the game during live (needs the floating panel permission). With Entire screen capture it also appears in the stream; with Single app capture it does not", "Live me viewers ki chat game ke upar halki si dikhti hai (floating panel wali permission chahiye). Poori screen capture me ye stream me bhi dikhegi, Single app capture me nahi"), chatOnGame) {
                        chatOnGame = it; com.tgk.studio.core.ui.settings.TgkSettings.setChatOnGame(ctx, it)
                    }
                }
            }
        }

        item {
            Text(
                "MORE",
                style = MaterialTheme.typography.labelMedium,
                color = TgkPalette.TextMuted,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        }
        listOf(
            Triple("Creator Hub", "Templates, overlays aur creator tools", TgkRoute.CreatorHub),
            Triple("Analytics", "Bitrate, dropped frames, battery", TgkRoute.Analytics),
            Triple("Multi-Stream (stream key se)", "Custom RTMP ya manual stream key destinations", TgkRoute.Multistream),
        ).forEach { (title, subtitle, route) ->
            item {
                Surface(
                    onClick = { onNavigate(route) },
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                        }
                        Text(">", color = TgkPalette.TextMuted)
                    }
                }
            }
        }

        item {
            Text(
                "ABOUT",
                style = MaterialTheme.typography.labelMedium,
                color = TgkPalette.TextMuted,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        }
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("TGK Live Studio", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                    Text(
                        TgkI18n.t("Stream keys and login tokens stay encrypted in this phone's secure storage only and never appear in logs.", "Stream keys aur login tokens sirf is phone ke secure storage me encrypted rehte hain, logs me kabhi nahi aate."),
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )
                }
            }
        }
    }
}
