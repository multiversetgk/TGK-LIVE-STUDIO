package com.tgk.studio.feature.chat.navigation

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.tgk.studio.domain.interaction.AnimatedReactionType
import com.tgk.studio.domain.interaction.AnimatedTextTemplateId
import com.tgk.studio.domain.interaction.AvatarExpression
import com.tgk.studio.domain.interaction.BackgroundEffectMode
import com.tgk.studio.domain.interaction.CameraFilterPreset
import com.tgk.studio.domain.interaction.ChatOverlayStyle
import com.tgk.studio.domain.interaction.CustomTgkEffectId
import com.tgk.studio.domain.interaction.VtuberAndInteractionManager
import com.tgk.studio.domain.interaction.VtuberAndInteractionState
import com.tgk.studio.domain.interaction.VtuberAvatarMode
import com.tgk.studio.domain.interaction.VtuberBackgroundMode
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class ChatStudioUiState(
    val activeBroadcastCount: Int = 0,
    val statusNotice: String = "Start an authorized YouTube Live or Facebook Live broadcast to stream real platform chat messages.",
    val interaction: VtuberAndInteractionState = VtuberAndInteractionState(),
)

@HiltViewModel
class ChatStudioViewModel @Inject constructor(
    multiOutputEngine: MultiOutputEngine,
    private val interactionManager: VtuberAndInteractionManager,
) : ViewModel() {
    val state: StateFlow<ChatStudioUiState> = combine(
        multiOutputEngine.snapshot,
        interactionManager.state,
    ) { snap, interaction ->
        val liveCount = snap.statuses.values.count { it is OutputConnectionStatus.Live }
        ChatStudioUiState(
            activeBroadcastCount = liveCount,
            statusNotice = if (liveCount > 0) {
                "Listening for official API chat messages across $liveCount active broadcast(s)."
            } else {
                "Offline: No active broadcast. Official YouTube Live Chat API and Meta Graph Live Comments connect automatically when a live broadcast is bound."
            },
            interaction = interaction,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatStudioUiState())

    fun selectAvatarMode(mode: VtuberAvatarMode) = interactionManager.setAvatarMode(mode)
    fun selectExpression(expression: AvatarExpression) = interactionManager.setExpression(expression)
    fun selectBackground(mode: VtuberBackgroundMode) = interactionManager.setBackground(mode)
    fun updateAvatarScale(scale: Float) {
        val current = state.value.interaction.vtuber.transform
        interactionManager.updateAvatarTransform(current.copy(scale = scale))
    }

    fun toggleHighlightMessage(messageId: String) = interactionManager.toggleHighlightMessage(messageId)
    fun updateChatOverlayStyle(style: ChatOverlayStyle) = interactionManager.updateChatOverlayStyle(style)

    fun setCameraFilter(preset: CameraFilterPreset) = interactionManager.setCameraFilter(preset)
    fun setBackgroundEffect(mode: BackgroundEffectMode) = interactionManager.setBackgroundEffect(mode)
    fun toggleSticker(id: String) = interactionManager.toggleSticker(id)
    fun toggleCustomTgkEffect(id: CustomTgkEffectId) = interactionManager.toggleCustomTgkEffect(id)
    fun triggerReaction(type: AnimatedReactionType) = interactionManager.triggerAnimatedReaction(type)
    fun selectTextTemplate(templateId: AnimatedTextTemplateId) {
        val current = state.value.interaction.effects.textTemplate
        interactionManager.updateAnimatedTextTemplate(
            current.copy(templateId = templateId, visible = true),
        )
    }
}

fun NavGraphBuilder.chatScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Chat> {
        ChatStudioScreen(layoutMode = layoutMode)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatStudioScreen(
    layoutMode: StudioLayoutMode,
    viewModel: ChatStudioViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp
    var activeTab by remember { mutableIntStateOf(0) }
    // "Live Effects" (camera filters / stickers) is hidden: those toggles do not render on the video yet.
    val tabs = listOf("Live Chat", "VTuber Rig")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background),
    ) {
        TabRow(
            selectedTabIndex = activeTab,
            containerColor = TgkPalette.SurfacePanel,
            contentColor = TgkPalette.NeonCyan,
        ) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(title, fontWeight = FontWeight.SemiBold) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (activeTab) {
                0 -> {
                    item {
                        Text(
                            text = "Unified Live Chat & Overlay Studio",
                            style = MaterialTheme.typography.titleLarge,
                            color = TgkPalette.TextPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Official YouTube Live Chat API & Meta Graph Live Comments — zero simulated viewer messages.",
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
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (ui.activeBroadcastCount > 0) "Live Chat Connected" else "Awaiting Authorized Live Broadcast",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TgkPalette.NeonCyan,
                                )
                                Text(
                                    text = ui.statusNotice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TgkPalette.TextSecondary,
                                )
                                ui.interaction.chatChannels.forEach { ch ->
                                    Text(
                                        text = "${ch.accountLabel}: ${ch.status.name} · ${ch.statusMessage}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TgkPalette.TextPrimary,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        val style = ui.interaction.chatOverlayStyle
                        Surface(
                            color = TgkPalette.SurfacePanel,
                            border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(TgkI18n.t("Chat Overlay Customization", "Chat overlay customize karo"), style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                Text(
                                    text = "Message Opacity: ${(style.messageOpacity * 100).toInt()}% · Font: ${style.fontFamily} ${style.fontSizeSp}sp",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TgkPalette.NeonCyan,
                                )
                                Slider(
                                    value = style.messageOpacity,
                                    onValueChange = { viewModel.updateChatOverlayStyle(style.copy(messageOpacity = it)) },
                                    valueRange = 0.2f..1.0f,
                                )
                            }
                        }
                    }

                    items(ui.interaction.chatMessages, key = { it.id }) { msg ->
                        Surface(
                            color = TgkPalette.SurfacePanel,
                            border = BorderStroke(
                                1.dp,
                                if (msg.isHighlighted) TgkPalette.NeonCyan else TgkPalette.BorderHairline,
                            ),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${msg.platform.name} · ${msg.authorName}", color = TgkPalette.NeonCyan, fontWeight = FontWeight.SemiBold)
                                    Text(msg.text, color = TgkPalette.TextPrimary)
                                }
                                OutlinedButton(onClick = { viewModel.toggleHighlightMessage(msg.id) }) {
                                    Text(if (msg.isHighlighted) "Unpin" else "Highlight")
                                }
                            }
                        }
                    }
                }

                1 -> {
                    val vt = ui.interaction.vtuber
                    item {
                        Text(
                            text = "TGK VTuber & PNGTuber Studio",
                            style = MaterialTheme.typography.titleLarge,
                            color = TgkPalette.TextPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "2D PNG, Voice-Responsive PNGTuber, Animated GIF & Expandable 3D Rig Architecture.",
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
                                Text(TgkI18n.t("Avatar Mode", "Avatar mode"), style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VtuberAvatarMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = vt.mode == mode,
                                            onClick = { viewModel.selectAvatarMode(mode) },
                                            label = { Text(mode.name.replace('_', ' ')) },
                                        )
                                    }
                                }
                                Text(vt.threeDAdapterNotice, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)

                                Text(TgkI18n.t("Avatar Expressions", "Avatar expressions"), style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AvatarExpression.entries.forEach { expr ->
                                        FilterChip(
                                            selected = vt.activeExpression == expr,
                                            onClick = { viewModel.selectExpression(expr) },
                                            label = { Text(expr.displayName) },
                                        )
                                    }
                                }

                                Text(TgkI18n.t("Custom Background", "Custom background"), style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VtuberBackgroundMode.entries.forEach { bg ->
                                        FilterChip(
                                            selected = vt.backgroundMode == bg,
                                            onClick = { viewModel.selectBackground(bg) },
                                            label = { Text(bg.name.replace('_', ' ')) },
                                        )
                                    }
                                }

                                Text("Avatar Scale: ${(vt.transform.scale * 100).toInt()}%", color = TgkPalette.NeonCyan)
                                Slider(
                                    value = vt.transform.scale,
                                    onValueChange = { viewModel.updateAvatarScale(it) },
                                    valueRange = 0.25f..2.2f,
                                )
                            }
                        }
                    }
                }

                else -> {
                    val fx = ui.interaction.effects
                    item {
                        Text(
                            text = "TGK Live Effects Deck",
                            style = MaterialTheme.typography.titleLarge,
                            color = TgkPalette.TextPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Camera filters, background effects, animated stickers, reactions, custom TGK effects & text templates.",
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
                                Text("Camera Filters", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CameraFilterPreset.entries.forEach { filter ->
                                        FilterChip(
                                            selected = fx.cameraFilter == filter,
                                            onClick = { viewModel.setCameraFilter(filter) },
                                            label = { Text(filter.displayName) },
                                        )
                                    }
                                }

                                Text("Background Effects", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BackgroundEffectMode.entries.forEach { bgFx ->
                                        FilterChip(
                                            selected = fx.backgroundEffect == bgFx,
                                            onClick = { viewModel.setBackgroundEffect(bgFx) },
                                            label = { Text(bgFx.displayName) },
                                        )
                                    }
                                }

                                Text("Custom TGK Effects", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CustomTgkEffectId.entries.forEach { tgkFx ->
                                        FilterChip(
                                            selected = tgkFx in fx.activeCustomTgkEffects,
                                            onClick = { viewModel.toggleCustomTgkEffect(tgkFx) },
                                            label = { Text(tgkFx.displayName) },
                                        )
                                    }
                                }

                                Text("Animated Stickers", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    fx.stickers.forEach { stk ->
                                        FilterChip(
                                            selected = stk.active,
                                            onClick = { viewModel.toggleSticker(stk.id) },
                                            label = { Text(stk.label) },
                                        )
                                    }
                                }

                                Text("Animated Reactions", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AnimatedReactionType.entries.forEach { reaction ->
                                        Button(
                                            onClick = { viewModel.triggerReaction(reaction) },
                                            colors = ButtonDefaults.buttonColors(containerColor = TgkPalette.ElectricBlue),
                                        ) {
                                            Text(reaction.displayName)
                                        }
                                    }
                                }

                                Text("Animated Text Templates", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AnimatedTextTemplateId.entries.forEach { tpl ->
                                        FilterChip(
                                            selected = fx.textTemplate.visible && fx.textTemplate.templateId == tpl,
                                            onClick = { viewModel.selectTextTemplate(tpl) },
                                            label = { Text(tpl.displayName) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
