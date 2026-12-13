package com.tgk.studio.feature.settings.navigation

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

fun NavGraphBuilder.settingsScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Settings> {
        SettingsScreen(layoutMode = layoutMode)
    }
}

@Composable
fun SettingsScreen(layoutMode: StudioLayoutMode) {
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
                        "Stream keys aur login tokens sirf is phone ke secure storage me encrypted rehte hain, logs me kabhi nahi aate.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )
                }
            }
        }
    }
}
