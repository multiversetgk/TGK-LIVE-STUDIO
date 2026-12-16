package com.tgk.studio.feature.scenes.navigation

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.creator.CreatorStudioManager
import com.tgk.studio.domain.creator.CreatorStudioPresetId
import com.tgk.studio.domain.creator.CreatorStudioState
import com.tgk.studio.domain.creator.SceneTransitionType
import com.tgk.studio.domain.model.OrientationProfile
import com.tgk.studio.domain.studio.SceneWorkspaceState
import com.tgk.studio.domain.studio.StudioSceneService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class ScenesViewModel @Inject constructor(
    private val sceneService: StudioSceneService,
    private val creatorStudioManager: CreatorStudioManager,
) : ViewModel() {
    val legacyState: StateFlow<SceneWorkspaceState> = sceneService.state
    val studioState: StateFlow<CreatorStudioState> = creatorStudioManager.state

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun applyPreset(presetId: CreatorStudioPresetId) {
        creatorStudioManager.applyPreset(presetId)
        _statusMessage.value = "Applied ${presetId.name.replace('_', ' ')} preset (independent 16:9 + 9:16 scenes)."
    }

    fun createScene(name: String, orientation: OrientationProfile, transition: SceneTransitionType) {
        val result = creatorStudioManager.createScene(name, orientation, transition)
        sceneService.createScene(name, orientation)
        if (result is TgkResult.Failure) {
            _statusMessage.value = result.error.userMessage
        } else {
            _statusMessage.value = "Created ${orientation.name} scene '$name'."
        }
    }

    fun duplicateScene(sceneId: String) {
        val res = creatorStudioManager.duplicateScene(sceneId)
        if (res is TgkResult.Success) {
            _statusMessage.value = "Duplicated scene -> '${res.data.name}'."
        }
    }

    fun renameScene(sceneId: String, newName: String) {
        val res = creatorStudioManager.renameScene(sceneId, newName)
        if (res is TgkResult.Failure) {
            _statusMessage.value = res.error.userMessage
        } else {
            _statusMessage.value = "Renamed scene to '$newName'."
        }
    }

    fun switchScene(sceneId: String) {
        val res = creatorStudioManager.switchScene(sceneId)
        if (res is TgkResult.Success) {
            val target = res.data
            _statusMessage.value = "Switched ${target.orientation.name} program to '${target.name}' (${target.transition.name})."
        }
    }

    fun setTransition(sceneId: String, transition: SceneTransitionType, durationMs: Int = 350) {
        creatorStudioManager.setSceneTransition(sceneId, transition, durationMs)
    }

    fun createSourceGroup(sceneId: String, groupName: String) {
        val layerIds = studioState.value.layers.take(2).map { it.id }
        val res = creatorStudioManager.groupLayersInScene(sceneId, groupName, layerIds)
        if (res is TgkResult.Failure) {
            _statusMessage.value = res.error.userMessage
        } else {
            _statusMessage.value = "Grouped ${layerIds.size} sources into '$groupName'."
        }
    }

    fun toggleGroupVisibility(sceneId: String, groupId: String) {
        creatorStudioManager.toggleGroupVisibility(sceneId, groupId)
    }

    fun saveProfile(profileName: String) {
        sceneService.saveSceneProfile(profileName)
        _statusMessage.value = "Saved scene profile '$profileName'."
    }
}

fun NavGraphBuilder.scenesScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Scenes> {
        ScenesScreen(layoutMode = layoutMode)
    }
}

@Composable
fun ScenesScreen(
    layoutMode: StudioLayoutMode,
    viewModel: ScenesViewModel = hiltViewModel(),
) {
    val state by viewModel.studioState.collectAsStateWithLifecycle()
    val legacyState by viewModel.legacyState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var newSceneName by remember { mutableStateOf("") }
    var selectedTransition by remember { mutableStateOf(SceneTransitionType.CROSSFADE) }
    var newGroupName by remember { mutableStateOf("") }
    var renameDraft by remember { mutableStateOf("") }
    var renamingSceneId by remember { mutableStateOf<String?>(null) }
    var profileName by remember { mutableStateOf("") }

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
                text = TgkI18n.t("Creator Studio · Scene Manager", "Creator Studio · Scene Manager"),
                style = MaterialTheme.typography.titleLarge,
                color = TgkPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "7 broadcast presets, independent 16:9 Landscape & 9:16 Portrait scenes, source grouping, transitions, duplicate, rename, and profiles.",
                style = MaterialTheme.typography.bodySmall,
                color = TgkPalette.TextSecondary,
            )
        }

        // 7 Built-In Broadcast Presets
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.NeonCyan),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Broadcast Presets (7 Licensed Packs)",
                        style = MaterialTheme.typography.titleSmall,
                        color = TgkPalette.TextPrimary,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(CreatorStudioPresetId.entries) { preset ->
                            FilterChip(
                                selected = state.activePreset == preset,
                                onClick = { viewModel.applyPreset(preset) },
                                label = { Text(preset.name.replace('_', ' ')) },
                            )
                        }
                    }
                    statusMessage?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = TgkPalette.NeonCyan)
                    }
                }
            }
        }

        // Independent 16:9 / 9:16 Active Scene Summary
        item {
            val active16x9 = state.scenes.firstOrNull { it.id == state.activeLandscapeSceneId }
            val active9x16 = state.scenes.firstOrNull { it.id == state.activePortraitSceneId }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.ElectricBlue),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("LIVE 16:9 LANDSCAPE", style = MaterialTheme.typography.labelSmall, color = TgkPalette.NeonCyan)
                        Text(active16x9?.name ?: "None", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                    }
                }
                Surface(
                    color = TgkPalette.SurfacePanel,
                    border = BorderStroke(1.dp, TgkPalette.AccentPurple),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("LIVE 9:16 PORTRAIT", style = MaterialTheme.typography.labelSmall, color = TgkPalette.AccentPurple)
                        Text(active9x16?.name ?: "None", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                    }
                }
            }
        }

        // Create New Scene + Transition + Save Profile
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newSceneName,
                        onValueChange = { newSceneName = it },
                        label = { Text(TgkI18n.t("New Scene Name", "Naye scene ka naam")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(SceneTransitionType.entries) { tr ->
                            FilterChip(
                                selected = selectedTransition == tr,
                                onClick = { selectedTransition = tr },
                                label = { Text(tr.name.replace('_', ' ')) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.createScene(
                                    newSceneName.ifBlank { "Landscape Scene" },
                                    OrientationProfile.LANDSCAPE_16_9,
                                    selectedTransition,
                                )
                                newSceneName = ""
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = TgkPalette.ElectricBlue),
                        ) { Text(TgkI18n.t("Create 16:9", "16:9 banao")) }
                        OutlinedButton(
                            onClick = {
                                viewModel.createScene(
                                    newSceneName.ifBlank { "Portrait Scene" },
                                    OrientationProfile.PORTRAIT_9_16,
                                    selectedTransition,
                                )
                                newSceneName = ""
                            },
                        ) { Text(TgkI18n.t("Create 9:16", "9:16 banao"), color = TgkPalette.AccentPurple) }
                    }
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        label = { Text(TgkI18n.t("Save Scene Profile Name", "Scene profile ka naam save karo")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = {
                            if (profileName.isNotBlank()) {
                                viewModel.saveProfile(profileName)
                                profileName = ""
                            }
                        },
                    ) { Text("Save Profile (${legacyState.savedProfiles.size} saved)", color = TgkPalette.NeonCyan) }
                }
            }
        }

        // Scene Deck Cards with Transitions & Source Grouping
        items(state.scenes, key = { it.id }) { scene ->
            val isActive = scene.id == state.activeLandscapeSceneId || scene.id == state.activePortraitSceneId
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, if (isActive) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(scene.name, style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                            Text(
                                "${scene.orientation.name} · ${scene.transition.name} (${scene.transitionDurationMs}ms) · ${scene.groups.size} group(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.TextSecondary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { viewModel.duplicateScene(scene.id) }) {
                                Text(TgkI18n.t("Duplicate", "Copy banao"), color = TgkPalette.TextPrimary)
                            }
                            Button(
                                onClick = { viewModel.switchScene(scene.id) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isActive) TgkPalette.ElectricBlue else TgkPalette.SurfaceElevated,
                                ),
                            ) { Text(if (isActive) "LIVE" else "Switch") }
                        }
                    }

                    if (renamingSceneId == scene.id) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = renameDraft,
                                onValueChange = { renameDraft = it },
                                label = { Text(TgkI18n.t("Rename Scene", "Scene ka naam badlo")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(onClick = {
                                viewModel.renameScene(scene.id, renameDraft)
                                renamingSceneId = null
                            }) { Text(TgkI18n.t("Save", "Save karo")) }
                        }
                    } else {
                        OutlinedButton(onClick = {
                            renamingSceneId = scene.id
                            renameDraft = scene.name
                        }) { Text(TgkI18n.t("Rename", "Naam badlo"), color = TgkPalette.TextSecondary) }
                    }

                    // Transition Selector per scene
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(SceneTransitionType.entries) { tr ->
                            FilterChip(
                                selected = scene.transition == tr,
                                onClick = { viewModel.setTransition(scene.id, tr) },
                                label = { Text(tr.name.replace('_', ' ')) },
                            )
                        }
                    }

                    // Source Groups + Group Visibility Toggle
                    scene.groups.forEach { group ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Group: ${group.name} (${group.layerIds.size} sources)",
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.NeonCyan,
                            )
                            OutlinedButton(onClick = { viewModel.toggleGroupVisibility(scene.id, group.id) }) {
                                Text(if (group.visible) "Hide Group" else "Show Group", color = TgkPalette.TextPrimary)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newGroupName,
                            onValueChange = { newGroupName = it },
                            label = { Text(TgkI18n.t("New Source Group", "Naya source group")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = {
                            viewModel.createSourceGroup(scene.id, newGroupName.ifBlank { "HUD Group" })
                            newGroupName = ""
                        }) { Text("+ Group", color = TgkPalette.AccentPurple) }
                    }
                }
            }
        }
    }
}
