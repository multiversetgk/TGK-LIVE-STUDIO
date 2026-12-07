package com.tgk.studio.feature.livestudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.domain.gaming.GamingPerformancePreset
import com.tgk.studio.domain.gaming.GamingScreencastController
import com.tgk.studio.domain.gaming.ScreencastCaptureMode
import com.tgk.studio.domain.gaming.ScreencastCompositionLayout
import com.tgk.studio.domain.gaming.ScreencastFrameOutputMode
import kotlin.math.roundToInt

/**
 * Native Jetpack Compose Advanced Gaming Screencast studio screen.
 * Configures MediaProjection capture modes (Full Screen / Android 14+ Selected App),
 * independent 16:9 & 9:16 composition, performance presets, separate Mic & Internal Device Audio,
 * instant Privacy Screen frame replacement, and SYSTEM_ALERT_WINDOW floating control panel.
 */
@Composable
fun GamingScreencastScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
    viewModel: GamingScreencastViewModel = hiltViewModel(),
) {
    val state by viewModel.screencastState.collectAsState()
    val errorMsg by viewModel.lastError.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E14))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "GAMING SCREENCAST",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "MediaProjection · OpenGL ES Privacy Gate · Floating Control Panel",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8),
                )
            }
            OutlinedButton(onClick = { onNavigate(TgkRoute.LiveStudio) }) {
                Text("Live Studio")
            }
        }

        if (errorMsg != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x33EF4444))
                    .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(10.dp))
                    .padding(12.dp),
            ) {
                Text(text = errorMsg ?: "", color = Color(0xFFFCA5A5))
            }
        }

        // Capture Mode Selector
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF181D28))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Capture Mode", color = Color.White, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScreencastCaptureMode.entries.forEach { mode ->
                    val selected = state.captureMode == mode
                    Button(
                        onClick = { viewModel.selectCaptureMode(mode) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) Color(0xFF287BFF) else Color(0xFF11151E),
                        ),
                    ) {
                        Text(
                            if (mode == ScreencastCaptureMode.FULL_SCREEN) "Full Screen" else "Selected App (API 34+)",
                        )
                    }
                }
            }
        }

        // Composition Layout (16:9 / 9:16 / Independent Dual 9:16 + 16:9)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF181D28))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Output Composition", color = Color.White, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScreencastCompositionLayout.entries.forEach { layout ->
                    val selected = state.compositionLayout == layout
                    Button(
                        onClick = { viewModel.selectCompositionLayout(layout) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) Color(0xFF00E5FF) else Color(0xFF11151E),
                            contentColor = if (selected) Color(0xFF0B0E14) else Color.White,
                        ),
                    ) {
                        Text(
                            when (layout) {
                                ScreencastCompositionLayout.LANDSCAPE_16_9 -> "16:9"
                                ScreencastCompositionLayout.PORTRAIT_9_16 -> "9:16"
                                ScreencastCompositionLayout.DUAL_INDEPENDENT_9_16_AND_16_9 -> "Dual 9:16+16:9"
                            },
                        )
                    }
                }
            }
        }

        // Performance Presets
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF181D28))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Performance Presets", color = Color.White, fontWeight = FontWeight.SemiBold)
            GamingPerformancePreset.entries.forEach { preset ->
                val active = state.preset == preset
                OutlinedButton(
                    onClick = { viewModel.applyPerformancePreset(preset) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "${if (active) "[ACTIVE] " else ""}${preset.displayName} · ${preset.targetWidth}x${preset.targetHeight} @ ${preset.targetFps}fps · ${preset.targetBitrateKbps} kbps",
                        color = if (active) Color(0xFF00E5FF) else Color(0xFFCBD5E1),
                    )
                }
            }
        }

        // Privacy Screen & Floating Control Panel Actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF181D28))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Output Gate: ${state.frameOutputMode.name}",
                color = if (state.frameOutputMode == ScreencastFrameOutputMode.PRIVACY_SCENE) {
                    Color(0xFF8B5CF6)
                } else {
                    Color(0xFF00E5FF)
                },
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.togglePrivacyScreen() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.privacyScreen.enabled) Color(0xFF8B5CF6) else Color(0xFF287BFF),
                    ),
                ) {
                    Text(if (state.privacyScreen.enabled) "Disable Privacy Screen" else "Enable Privacy Screen")
                }
                Button(
                    onClick = { viewModel.toggleFloatingPanel() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (state.floatingPanel.visible) "Hide Floating Panel" else "Show Floating Panel")
                }
            }
        }

        // Separate Microphone & Internal Device Audio Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF181D28))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Separate Gaming Audio Buses", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(
                text = "Microphone (${GamingScreencastController.formatVolumePercent(state.audioMix.micVolume)}%)",
                color = Color(0xFFCBD5E1),
            )
            Slider(
                value = state.audioMix.micVolume,
                onValueChange = { viewModel.setMicVolume(it) },
                valueRange = 0f..1.5f,
            )
            Text(
                text = "Internal Game Audio (${GamingScreencastController.formatVolumePercent(state.audioMix.internalAudioVolume)}%)",
                color = Color(0xFFCBD5E1),
            )
            Slider(
                value = state.audioMix.internalAudioVolume,
                onValueChange = { viewModel.setInternalAudioVolume(it) },
                valueRange = 0f..1.5f,
                enabled = state.compliance.internalAudioCaptureSupported && state.audioMix.internalAudioPolicyPermitted,
            )
        }

        // Gaming Telemetry Readout
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF181D28))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val t = state.telemetry
            Text("Live Gaming Telemetry", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(
                text = "Health: ${t.streamHealth.name} · Gameplay ${t.gameplayFps.roundToInt()} FPS · Stream ${t.streamFps.roundToInt()} FPS",
                color = Color(0xFF00E5FF),
            )
            Text(
                text = "Bitrate ${t.bitrateKbps} kbps · Dropped ${t.droppedFrames} · Latency ${t.networkLatencyMs} ms · Battery ${t.batteryPercent}% · Thermal ${t.thermalStatus.name}",
                color = Color(0xFF94A3B8),
            )
        }
    }
}
