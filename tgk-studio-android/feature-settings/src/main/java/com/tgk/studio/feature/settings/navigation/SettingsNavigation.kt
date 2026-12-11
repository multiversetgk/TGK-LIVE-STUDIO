package com.tgk.studio.feature.settings.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
    var autoReconnect by remember { mutableStateOf(true) }
    var preferHardwareEncoders by remember { mutableStateOf(true) }
    var redactLogs by remember { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Studio Settings & Security",
                style = MaterialTheme.typography.titleLarge,
                color = TgkPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
            )
        }

        item { AccountsSection() }

        item { OverlaySettingsSection() }

        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Broadcast & Hardware Policy", style = MaterialTheme.typography.titleSmall, color = TgkPalette.NeonCyan)
                    SettingToggleRow(
                        title = "Automatic Network Reconnect",
                        subtitle = "Exponential backoff reconnect with SPS/PPS header replay.",
                        checked = autoReconnect,
                        onCheckedChange = { autoReconnect = it },
                    )
                    SettingToggleRow(
                        title = "Enforce Hardware MediaCodec Encoders",
                        subtitle = "Prevent silent software fallback that overloads mobile CPU.",
                        checked = preferHardwareEncoders,
                        onCheckedChange = { preferHardwareEncoders = it },
                    )
                    SettingToggleRow(
                        title = "Strict Stream Key Log Redaction",
                        subtitle = "All RTMP/RTMPS credentials are encrypted in Android Keystore (AES-256-GCM).",
                        checked = redactLogs,
                        onCheckedChange = { redactLogs = it },
                    )
                }
            }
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
                    Text("Security Guarantees", style = MaterialTheme.typography.titleSmall, color = TgkPalette.AccentPurple)
                    Text("· Zero OAuth client secrets compiled into APK (AppAuth PKCE flow)", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                    Text("· Android Keystore AES-256-GCM encryption for all stream keys", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                    Text("· Cleartext HTTP blocked via network_security_config.xml", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
