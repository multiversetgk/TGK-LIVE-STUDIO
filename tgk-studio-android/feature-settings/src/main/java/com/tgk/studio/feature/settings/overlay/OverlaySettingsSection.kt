package com.tgk.studio.feature.settings.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

    Surface(
        color = TgkPalette.SurfacePanel,
        border = BorderStroke(1.dp, TgkPalette.BorderHairline),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Screen Overlay", style = MaterialTheme.typography.titleSmall, color = TgkPalette.NeonCyan)
                TextButton(onClick = { viewModel.update { OverlayPrefs() } }) { Text("Reset") }
            }
            Text(
                "Game ke upar dikhne wala floating panel (chat, audio, scenes, stats).",
                style = MaterialTheme.typography.bodySmall,
                color = TgkPalette.TextSecondary,
            )

            Text("Transparency · ${prefs.opacityPercent}% opaque", style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            Slider(
                value = prefs.opacityPercent.toFloat(),
                onValueChange = { v -> viewModel.update { it.copy(opacityPercent = v.toInt()) } },
                valueRange = OverlayPrefs.MIN_OPACITY.toFloat()..OverlayPrefs.MAX_OPACITY.toFloat(),
            )

            Text("Panel size", style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OverlayPanelSize.entries.forEach { option ->
                    OutlinedButton(
                        onClick = { viewModel.update { it.copy(size = option) } },
                        border = BorderStroke(
                            1.dp,
                            if (prefs.size == option) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                        ),
                    ) { Text(option.label, style = MaterialTheme.typography.labelSmall) }
                }
            }

            Text("Panel tabs", style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            OverlayTab.entries.forEach { tab ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tab.label, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                    Switch(
                        checked = tab !in prefs.hiddenTabs,
                        onCheckedChange = { show ->
                            viewModel.update {
                                it.copy(hiddenTabs = if (show) it.hiddenTabs - tab else it.hiddenTabs + tab)
                            }
                        },
                    )
                }
            }

            Text("Privacy screen auto-off", style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OverlayPrefs.AUTO_OFF_CHOICES_SEC.forEach { sec ->
                    OutlinedButton(
                        onClick = { viewModel.update { it.copy(privacyAutoOffSec = sec) } },
                        border = BorderStroke(
                            1.dp,
                            if (prefs.privacyAutoOffSec == sec) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                        ),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                    ) { Text(autoOffLabel(sec), style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
    }
}
