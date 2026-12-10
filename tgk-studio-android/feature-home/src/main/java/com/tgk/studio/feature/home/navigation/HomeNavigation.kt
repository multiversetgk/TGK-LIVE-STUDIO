package com.tgk.studio.feature.home.navigation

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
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
import com.tgk.studio.domain.audio.AudioMixerEngine
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.studio.SavedSceneProfile
import com.tgk.studio.domain.studio.StudioOverlayService
import com.tgk.studio.domain.studio.StudioSceneService
import com.tgk.studio.feature.home.HomeDashboardScreen
import com.tgk.studio.feature.home.ProfileHubScreen
import com.tgk.studio.feature.home.StudioHubScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

fun NavGraphBuilder.homeScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
) {
    composable<TgkRoute.Home> {
        HomeDashboardScreen(
            layoutMode = layoutMode,
            onNavigate = onNavigate,
        )
    }
}

fun NavGraphBuilder.studioHubScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
) {
    composable<TgkRoute.StudioHub> {
        StudioHubScreen(
            layoutMode = layoutMode,
            onNavigate = onNavigate,
        )
    }
}

fun NavGraphBuilder.profileScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
) {
    composable<TgkRoute.Profile> {
        ProfileHubScreen(
            layoutMode = layoutMode,
            onNavigate = onNavigate,
        )
    }
}

fun NavGraphBuilder.creatorHubScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
) {
    composable<TgkRoute.CreatorHub> {
        CreatorHubScreen(
            layoutMode = layoutMode,
            onNavigate = onNavigate,
        )
    }
}

data class CreatorHubUiState(
    val activeSceneName: String = "Main Camera 16:9",
    val sceneCount: Int = 0,
    val visibleOverlayCount: Int = 0,
    val totalOverlayCount: Int = 0,
    val armedDestinationCount: Int = 0,
    val totalDestinationCount: Int = 0,
    val encoderUsageLabel: String = "0/2",
    val micPermissionGranted: Boolean = false,
    val savedProfiles: List<SavedSceneProfile> = emptyList(),
)

@HiltViewModel
class CreatorHubViewModel @Inject constructor(
    private val multiOutputEngine: MultiOutputEngine,
    private val audioMixerEngine: AudioMixerEngine,
    private val sceneService: StudioSceneService,
    private val overlayService: StudioOverlayService,
) : ViewModel() {

    val uiState: StateFlow<CreatorHubUiState> = combine(
        multiOutputEngine.snapshot,
        audioMixerEngine.state,
        sceneService.state,
        overlayService.layers,
    ) { multiSnap, audioState, sceneState, overlayLayers ->
        val activeScene = sceneState.scenes.firstOrNull { it.id == sceneState.activeSceneId }
        val activeEncoders = multiSnap.capacity.activeHardwareVideoEncoders
        val maxEncoders = multiSnap.capacity.maxHardwareVideoEncoders
        CreatorHubUiState(
            activeSceneName = activeScene?.name ?: "No active scene",
            sceneCount = sceneState.scenes.size,
            visibleOverlayCount = overlayLayers.count { it.visible },
            totalOverlayCount = overlayLayers.size,
            armedDestinationCount = multiSnap.destinations.count { it.selectedForBatchStart },
            totalDestinationCount = multiSnap.destinations.size,
            encoderUsageLabel = "$activeEncoders/$maxEncoders",
            micPermissionGranted = audioState.compatibility.hasRecordAudioPermission,
            savedProfiles = sceneState.savedProfiles,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CreatorHubUiState(),
    )

    fun saveQuickProfile(name: String) {
        sceneService.saveSceneProfile(name)
    }

    fun loadProfile(profileId: String) {
        sceneService.loadSceneProfile(profileId)
    }
}

@Composable
fun CreatorHubScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
    viewModel: CreatorHubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val horizontalPadding = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 16.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 20.dp
        StudioLayoutMode.TABLET_PORTRAIT, StudioLayoutMode.TABLET_LANDSCAPE -> 28.dp
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(horizontal = horizontalPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "CREATOR HUB",
                        style = MaterialTheme.typography.labelMedium,
                        color = TgkPalette.AccentPurple,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Pre-Show Readiness & Production Profiles",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TgkPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Inspect real service readiness across scenes, overlays, microphone permissions, and multi-platform encoder allocation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onNavigate(TgkRoute.LiveStudio) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TgkPalette.NeonCyan,
                                contentColor = TgkPalette.OnNeonCyan,
                            ),
                        ) {
                            Text("Launch Live Studio", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = { onNavigate(TgkRoute.Scenes) }) {
                            Text("Scene Editor", color = TgkPalette.TextPrimary)
                        }
                        OutlinedButton(onClick = { onNavigate(TgkRoute.Overlays) }) {
                            Text("Overlay Editor", color = TgkPalette.TextPrimary)
                        }
                    }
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
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Pre-Flight Checklist (Live Engine State)",
                        style = MaterialTheme.typography.titleMedium,
                        color = TgkPalette.TextPrimary,
                    )
                    ReadinessRow(
                        label = "Active Scene",
                        value = "${state.activeSceneName} (${state.sceneCount} total)",
                        ready = state.sceneCount > 0,
                    )
                    ReadinessRow(
                        label = "Broadcast Overlays",
                        value = "${state.visibleOverlayCount}/${state.totalOverlayCount} visible",
                        ready = state.visibleOverlayCount > 0,
                    )
                    ReadinessRow(
                        label = "Multi-Stream Destinations",
                        value = "${state.armedDestinationCount}/${state.totalDestinationCount} armed · Encoders ${state.encoderUsageLabel}",
                        ready = state.armedDestinationCount > 0,
                    )
                    ReadinessRow(
                        label = "Microphone Permission",
                        value = if (state.micPermissionGranted) "Granted" else "RECORD_AUDIO required",
                        ready = state.micPermissionGranted,
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Saved Scene Profiles (${state.savedProfiles.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = TgkPalette.TextPrimary,
                )
                OutlinedButton(
                    onClick = { viewModel.saveQuickProfile("Show Profile ${state.savedProfiles.size + 1}") },
                ) {
                    Text("Save Current Profile", color = TgkPalette.NeonCyan)
                }
            }
        }

        if (state.savedProfiles.isEmpty()) {
            item {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No scene profiles saved yet. Configure scenes in Scene Editor and save a reusable profile snapshot.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(state.savedProfiles, key = { it.profileId }) { profile ->
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.profileName,
                                style = MaterialTheme.typography.titleSmall,
                                color = TgkPalette.TextPrimary,
                            )
                            Text(
                                text = "${profile.scenes.size} scenes captured",
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.TextSecondary,
                            )
                        }
                        OutlinedButton(onClick = { viewModel.loadProfile(profile.profileId) }) {
                            Text("Load", color = TgkPalette.NeonCyan)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadinessRow(
    label: String,
    value: String,
    ready: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TgkPalette.TextPrimary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = if (ready) TgkPalette.NeonCyan else TgkPalette.SignalWarning,
            fontWeight = FontWeight.Medium,
        )
    }
}
