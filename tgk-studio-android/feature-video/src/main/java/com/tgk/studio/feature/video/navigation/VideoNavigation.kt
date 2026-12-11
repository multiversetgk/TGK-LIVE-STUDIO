package com.tgk.studio.feature.video.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.streaming.MediaEngine
import com.tgk.studio.domain.streaming.StreamLifecycleState
import com.tgk.studio.domain.streaming.VideoSourceKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VideoStudioUiState(
    val sourceSelection: VideoSourceKind = VideoSourceKind.CAMERA_FRONT,
    val orientation: OutputOrientation = OutputOrientation.LANDSCAPE_16_9,
    val resolutionLabel: String = "1080p",
    val fps: Int = 60,
    val bitrateKbps: Int = 6000,
    val keyframeIntervalSec: Int = 2,
    val maxHardwareEncoders: Int = 2,
    val activeEncoders: Int = 0,
    val hardwareCodecSummary: String = "H.264 AVC Hardware Surface Encoder",
)

@HiltViewModel
class VideoStudioViewModel @Inject constructor(
    private val mediaEngine: MediaEngine,
    private val multiOutputEngine: MultiOutputEngine,
) : ViewModel() {

    private val localConfig = MutableStateFlow(VideoStudioUiState())

    val state: StateFlow<VideoStudioUiState> = combine(
        localConfig,
        multiOutputEngine.snapshot,
        mediaEngine.lifecycleState,
    ) { cfg, multi, _ ->
        cfg.copy(
            maxHardwareEncoders = multi.capacity.maxHardwareVideoEncoders,
            activeEncoders = multi.activePipelines.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VideoStudioUiState())

    fun selectCamera(source: VideoSourceKind) {
        applySource(source)
    }

    fun selectScreenCapture() {
        applySource(VideoSourceKind.SCREEN_CAPTURE)
    }

    fun selectOrientation(orientation: OutputOrientation) {
        localConfig.update { it.copy(orientation = orientation) }
    }

    /** Remembers the choice and, while live, really swaps the capture source behind the encoder. */
    private fun applySource(source: VideoSourceKind) {
        localConfig.update { it.copy(sourceSelection = source) }
        viewModelScope.launch {
            multiOutputEngine.selectVideoSource(source)
            if (mediaEngine.lifecycleState.value is StreamLifecycleState.Live) mediaEngine.switchVideoSource(source)
        }
    }

    fun selectResolution(label: String) {
        localConfig.update { it.copy(resolutionLabel = label) }
    }

    fun selectFps(fps: Int) {
        localConfig.update { it.copy(fps = fps) }
    }

    fun updateBitrateKbps(kbps: Int) {
        localConfig.update { it.copy(bitrateKbps = kbps.coerceIn(1500, 12000)) }
    }
}

fun NavGraphBuilder.videoScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Video> {
        VideoStudioScreen(layoutMode = layoutMode)
    }
}

@Composable
fun VideoStudioScreen(
    layoutMode: StudioLayoutMode,
    viewModel: VideoStudioViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "Video Studio",
                style = MaterialTheme.typography.titleLarge,
                color = TgkPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "CameraX lens routing, MediaProjection screen capture, 16:9 & 9:16 canvas profiles, and hardware MediaCodec encoder tuning.",
                style = MaterialTheme.typography.bodySmall,
                color = TgkPalette.TextSecondary,
            )
        }

        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Capture Source", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.selectCamera(VideoSourceKind.CAMERA_FRONT) },
                            colors = ButtonDefaults.buttonColors(containerColor = TgkPalette.ElectricBlue),
                        ) { Text("Front Cam") }
                        OutlinedButton(onClick = { viewModel.selectCamera(VideoSourceKind.CAMERA_BACK) }) {
                            Text("Back Cam", color = TgkPalette.TextPrimary)
                        }
                        OutlinedButton(onClick = { viewModel.selectScreenCapture() }) {
                            Text("Screen Capture", color = TgkPalette.NeonCyan)
                        }
                    }
                    Text(
                        text = "Hardware Encoders: ${ui.activeEncoders} / ${ui.maxHardwareEncoders} · ${ui.hardwareCodecSummary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Encoder Profile (${ui.resolutionLabel} · ${ui.fps} FPS · ${ui.bitrateKbps} kbps)",
                        style = MaterialTheme.typography.titleSmall,
                        color = TgkPalette.TextPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.selectOrientation(OutputOrientation.LANDSCAPE_16_9) }) {
                            Text("16:9 Landscape", color = TgkPalette.NeonCyan)
                        }
                        OutlinedButton(onClick = { viewModel.selectOrientation(OutputOrientation.PORTRAIT_9_16) }) {
                            Text("9:16 Portrait", color = TgkPalette.AccentPurple)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("1080p", "720p", "540p").forEach { res ->
                            OutlinedButton(onClick = { viewModel.selectResolution(res) }) {
                                Text(res, color = TgkPalette.TextPrimary)
                            }
                        }
                        listOf(30, 60).forEach { fps ->
                            OutlinedButton(onClick = { viewModel.selectFps(fps) }) {
                                Text("${fps}fps", color = TgkPalette.NeonCyan)
                            }
                        }
                    }
                    Slider(
                        value = ui.bitrateKbps.toFloat(),
                        onValueChange = { viewModel.updateBitrateKbps(it.toInt()) },
                        valueRange = 1500f..12000f,
                    )
                }
            }
        }
    }
}
