package com.tgk.studio.feature.recordings.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkPalette

fun NavGraphBuilder.recordingsScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Recordings> {
        RecordingsScreen(layoutMode = layoutMode)
    }
}

@Composable
fun RecordingsScreen(layoutMode: StudioLayoutMode) {
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Local MP4 Recordings",
            style = MaterialTheme.typography.titleLarge,
            color = TgkPalette.TextPrimary,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Hardware-encoded local Media3 MP4 recordings captured directly from your active encoder pipeline.",
            style = MaterialTheme.typography.bodySmall,
            color = TgkPalette.TextSecondary,
        )
        Surface(
            color = TgkPalette.SurfacePanel,
            border = BorderStroke(1.dp, TgkPalette.BorderHairline),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "No Recordings Saved Yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = TgkPalette.TextPrimary,
                )
                Text(
                    text = "Start a local MP4 recording from Live Studio to archive high-bitrate masters on device storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextSecondary,
                )
            }
        }
    }
}
