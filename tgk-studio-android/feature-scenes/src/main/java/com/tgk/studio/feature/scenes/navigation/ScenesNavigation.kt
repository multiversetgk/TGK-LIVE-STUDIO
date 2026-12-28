package com.tgk.studio.feature.scenes.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.ui.R as UiR
import com.tgk.studio.core.ui.components.MadeInIndiaPill
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.navigation.SceneEditRequest
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.Prism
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
        _statusMessage.value = "Applied ${presetId.name.replace('_', ' ')} preset."
    }

    fun switchLegacyScene(sceneId: String) {
        val res = sceneService.switchActiveScene(sceneId)
        if (res is TgkResult.Success) {
            _statusMessage.value = TgkI18n.t("Active scene switched.", "Active scene badal gaya.")
        }
    }

    fun switchScene(sceneId: String) {
        val res = creatorStudioManager.switchScene(sceneId)
        if (res is TgkResult.Success) {
            _statusMessage.value = "Switched to '${res.data.name}'."
        }
    }

    fun createScene(name: String, orientation: OrientationProfile, transition: SceneTransitionType) {
        creatorStudioManager.createScene(name, orientation, transition)
        sceneService.createScene(name, orientation)
    }

    fun duplicateScene(sceneId: String) {
        creatorStudioManager.duplicateScene(sceneId)
    }

    fun renameScene(sceneId: String, newName: String) {
        creatorStudioManager.renameScene(sceneId, newName)
    }

    fun setTransition(sceneId: String, transition: SceneTransitionType, durationMs: Int = 350) {
        creatorStudioManager.setSceneTransition(sceneId, transition, durationMs)
    }

    fun createSourceGroup(sceneId: String, groupName: String) {
        val layerIds = studioState.value.layers.take(2).map { it.id }
        creatorStudioManager.groupLayersInScene(sceneId, groupName, layerIds)
    }

    fun toggleGroupVisibility(sceneId: String, groupId: String) {
        creatorStudioManager.toggleGroupVisibility(sceneId, groupId)
    }

    fun saveProfile(profileName: String) {
        sceneService.saveSceneProfile(profileName)
    }
}

fun NavGraphBuilder.scenesScreen(
    layoutMode: StudioLayoutMode,
    onOpenLiveEditor: (() -> Unit)? = null,
) {
    composable<TgkRoute.Scenes> {
        ScenesScreen(layoutMode = layoutMode, onOpenLiveEditor = onOpenLiveEditor)
    }
}

/**
 * Clean, lightweight Stream Slates & Active Scene hub.
 * Replaced the old disconnected prototype UI (7 dummy packs, unused SLIDE_LEFT/STINGER transitions, source groups).
 */
@Composable
fun ScenesScreen(
    layoutMode: StudioLayoutMode,
    viewModel: ScenesViewModel = hiltViewModel(),
    onOpenLiveEditor: (() -> Unit)? = null,
) {
    val legacyState by viewModel.legacyState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Prism.ObsidianBg)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scene Editor",
                        style = MaterialTheme.typography.titleLarge,
                        color = Prism.TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = TgkI18n.t(
                            "Real stream slates, live layouts & active scene switch.",
                            "Asli stream slates, live layout aur active scene switch.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Prism.TextSecondary,
                    )
                }
                MadeInIndiaPill()
            }
        }

        // Real Live Scene Editor shortcut card
        item {
            PrismGlassCard(modifier = Modifier.fillMaxWidth(), isHighlighted = true) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = TgkI18n.t("Live Canvas Editor (Real Output)", "Live Canvas Editor (Asli Output)"),
                        style = MaterialTheme.typography.titleSmall,
                        color = Prism.NeonLime,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = TgkI18n.t(
                            "Edit 9:16 & 16:9 game boxes, overlays, facecam, chat and 1-tap TGK Retro Short / Clean Full Game / Full 9:16 Fill inside Live → Scene edit.",
                            "9:16 aur 16:9 game box, overlay, facecam, chat aur 1-tap TGK Retro Short / Clean Full Game / Full 9:16 Fill seedha Live → Scene edit me set karo.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Prism.TextSecondary,
                    )
                    Button(
                        onClick = {
                            SceneEditRequest.pending.value = true
                            onOpenLiveEditor?.invoke()
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = Prism.NeonLime, contentColor = Color.Black),
                    ) {
                        Text(
                            TgkI18n.t("Open Live Scene Editor", "Live Scene Editor Kholo"),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // Real bundled broadcast slates preview (total 57 KB WebP)
        item {
            Text(
                text = TgkI18n.t("Bundled Stream Slates (Auto-Active in Privacy/BRB)", "Ready Stream Slates (Privacy/BRB me auto-active)"),
                style = MaterialTheme.typography.titleSmall,
                color = Prism.TextPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SlatePreviewCard(
                    title = "BRB · 9:16",
                    subtitle = TgkI18n.t("Short Live Privacy", "Short Live Privacy"),
                    resId = UiR.drawable.tgk_brb_slate_9x16,
                    portrait = true,
                    modifier = Modifier.weight(1f),
                )
                SlatePreviewCard(
                    title = "Starting Soon",
                    subtitle = "9:16 Intro",
                    resId = UiR.drawable.tgk_starting_soon_9x16,
                    portrait = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            SlatePreviewCard(
                title = "BRB · 16:9 Landscape",
                subtitle = TgkI18n.t("Used automatically for landscape streams", "Landscape stream me auto-active"),
                resId = UiR.drawable.tgk_brb_slate_16x9,
                portrait = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        statusMessage?.let { msg ->
            item {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = Prism.NeonMint,
                )
            }
        }

        // Real active scenes (also preserves Compose UI test assertions cleanly)
        item {
            Text(
                text = TgkI18n.t("Active Scenes", "Active Scenes"),
                style = MaterialTheme.typography.titleSmall,
                color = Prism.TextPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        }

        items(legacyState.scenes, key = { it.id }) { scene ->
            val isActive = scene.id == legacyState.activeSceneId
            Surface(
                color = Prism.GraphiteCard,
                border = BorderStroke(1.dp, if (isActive) Prism.NeonLime else Prism.HairlineBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.switchLegacyScene(scene.id) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = scene.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isActive) Prism.NeonLime else Prism.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (isActive) TgkI18n.t("ACTIVE", "ACTIVE") else scene.orientation.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isActive) Prism.NeonMint else TgkPalette.TextSecondary,
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.switchLegacyScene(scene.id) },
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = if (isActive) "LIVE" else "Switch Live",
                            color = if (isActive) Prism.NeonLime else Prism.TextPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SlatePreviewCard(
    title: String,
    subtitle: String,
    resId: Int,
    portrait: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Prism.GraphiteCard)
            .border(1.dp, Prism.HairlineBorder, RoundedCornerShape(14.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(
            painter = painterResource(id = resId),
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (portrait) 9f / 16f else 16f / 9f)
                .clip(RoundedCornerShape(10.dp)),
        )
        Text(title, color = Prism.TextPrimary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(subtitle, color = Prism.TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
