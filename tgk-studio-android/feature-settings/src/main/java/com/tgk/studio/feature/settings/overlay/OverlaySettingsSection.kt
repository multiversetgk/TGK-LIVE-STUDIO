package com.tgk.studio.feature.settings.overlay

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPillChip
import com.tgk.studio.core.ui.components.PrismToggleSwitch
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.core.ui.theme.TgkPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class OverlaySettingsViewModel @Inject constructor(
    private val gateway: OverlaySettingsGateway,
) : ViewModel() {
    val prefs: StateFlow<OverlayPrefs> = gateway.prefs
    fun update(transform: (OverlayPrefs) -> OverlayPrefs) = gateway.update(transform)
}

private fun autoOffLabel(sec: Int): String = when {
    sec == 0 -> "Off"
    sec < 60 -> "${sec}s"
    else -> "${sec / 60}m"
}

/** "Screen Overlay": look & behaviour of the floating panel shown over games while screen-casting. */
@Composable
fun OverlaySettingsSection(viewModel: OverlaySettingsViewModel = hiltViewModel()) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var canDraw by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    // The user returns from the system settings screen: re-check the permission.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canDraw = Settings.canDrawOverlays(context) }

    PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(TgkI18n.t("Screen overlay", "Screen overlay"), style = MaterialTheme.typography.titleSmall, color = Prism.TextPrimary)
                TextButton(onClick = { viewModel.update { OverlayPrefs() } }) { Text(TgkI18n.t("Reset", "Reset"), color = Prism.TextSecondary) }
            }
            Text(
                TgkI18n.t("A floating panel shown over the game (chat, audio, scenes, stats).", "Game ke upar dikhne wala floating panel (chat, audio, scenes, stats)."),
                style = MaterialTheme.typography.bodySmall,
                color = TgkPalette.TextSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    TgkI18n.t("Show overlay during live", "Live ke dauran overlay dikhao"),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TgkPalette.TextPrimary,
                )
                PrismToggleSwitch(
                    checked = prefs.enabledDuringLive,
                    onCheckedChange = { on -> viewModel.update { it.copy(enabledDuringLive = on) } },
                )
            }
            if (!canDraw) {
                Text(
                    TgkI18n.t("The \"Display over other apps\" permission is needed to show the overlay.", "Overlay dikhne ke liye \"Display over other apps\" permission zaroori hai."),
                    style = MaterialTheme.typography.labelSmall,
                    color = TgkPalette.SignalWarning,
                )
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                ) { Text(TgkI18n.t("Allow permission", "Permission allow karo")) }
            } else {
                Text("Overlay permission: allowed ✓", style = MaterialTheme.typography.labelSmall, color = TgkPalette.SignalNominal)
            }

            Text(TgkI18n.t("Transparency · ${prefs.opacityPercent}% opaque", "Transparency · ${prefs.opacityPercent}% opaque"), style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            Slider(
                value = prefs.opacityPercent.toFloat(),
                onValueChange = { v -> viewModel.update { it.copy(opacityPercent = v.toInt()) } },
                valueRange = OverlayPrefs.MIN_OPACITY.toFloat()..OverlayPrefs.MAX_OPACITY.toFloat(),
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = Prism.NeonLime,
                    activeTrackColor = Prism.NeonLime,
                    inactiveTrackColor = androidx.compose.ui.graphics.Color(0xFF2A2E3F),
                ),
            )

            Text(TgkI18n.t("Panel size", "Panel ka size"), style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OverlayPanelSize.entries.forEach { option ->
                    PrismPillChip(
                        label = option.label,
                        selected = prefs.size == option,
                        onClick = { viewModel.update { it.copy(size = option) } },
                    )
                }
            }

            Text(TgkI18n.t("Panel tabs", "Panel ke tabs"), style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            OverlayTab.entries.forEach { tab ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tab.label, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                    PrismToggleSwitch(
                        checked = tab !in prefs.hiddenTabs,
                        onCheckedChange = { show ->
                            viewModel.update {
                                it.copy(hiddenTabs = if (show) it.hiddenTabs - tab else it.hiddenTabs + tab)
                            }
                        },
                    )
                }
            }

            Text(TgkI18n.t("Privacy screen auto-off", "Privacy screen auto-off"), style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OverlayPrefs.AUTO_OFF_CHOICES_SEC.forEach { sec ->
                    PrismPillChip(
                        label = autoOffLabel(sec),
                        selected = prefs.privacyAutoOffSec == sec,
                        onClick = { viewModel.update { it.copy(privacyAutoOffSec = sec) } },
                    )
                }
            }
        }
    }
}
