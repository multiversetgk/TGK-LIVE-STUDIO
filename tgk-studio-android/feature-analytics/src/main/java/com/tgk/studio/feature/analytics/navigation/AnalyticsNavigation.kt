package com.tgk.studio.feature.analytics.navigation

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.MultiOutputEngineSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class AnalyticsViewModel @Inject constructor(
    multiOutputEngine: MultiOutputEngine,
) : ViewModel() {
    val snapshot: StateFlow<MultiOutputEngineSnapshot> = multiOutputEngine.snapshot
}

fun NavGraphBuilder.analyticsScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Analytics> {
        AnalyticsScreen(layoutMode = layoutMode)
    }
}

@Composable
fun AnalyticsScreen(
    layoutMode: StudioLayoutMode,
    viewModel: AnalyticsViewModel = hiltViewModel(),
) {
    val snap by viewModel.snapshot.collectAsStateWithLifecycle()
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Stream Analytics & Device Telemetry",
                style = MaterialTheme.typography.titleLarge,
                color = TgkPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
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
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Hardware & Network Headroom",
                        style = MaterialTheme.typography.titleSmall,
                        color = TgkPalette.NeonCyan,
                    )
                    MetricRow("Hardware Encoders", "${snap.capacity.activeHardwareVideoEncoders} / ${snap.capacity.maxHardwareVideoEncoders}")
                    MetricRow("Measured Outbound Bitrate", "${snap.capacity.aggregateMeasuredBandwidthBps / 1000} kbps")
                    MetricRow("Estimated Uplink Ceiling", "${snap.capacity.estimatedUploadBandwidthBps / 1000} kbps")
                    MetricRow("Thermal Headroom", "${snap.capacity.thermalHeadroomPercent}%")
                    MetricRow("Active Shared Pipelines", "${snap.activePipelines.size}")
                }
            }
        }

        val telemetryList = snap.telemetry.values.toList()
        if (telemetryList.isEmpty()) {
            item {
                Text(
                    text = "Live per-destination bitrate, dropped frames, and packet counters will appear here once an output starts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextSecondary,
                )
            }
        } else {
            items(telemetryList, key = { it.outputId }) { item ->
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(item.outputId, style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                        MetricRow("Frames Sent", "${item.framesSent}")
                        MetricRow("Dropped Frames", "${item.droppedFrames} (${"%.1f".format(item.dropRatePercent)}%)")
                        MetricRow("Current Bandwidth", "${item.currentBandwidthBps / 1000} kbps")
                        MetricRow("Encoder", item.encoderName ?: "Standby")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextPrimary, fontWeight = FontWeight.Medium)
    }
}
