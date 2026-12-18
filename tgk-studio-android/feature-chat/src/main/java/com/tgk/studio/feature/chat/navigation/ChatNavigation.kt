package com.tgk.studio.feature.chat.navigation

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.ui.components.PrismBadge
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPillChip
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.Prism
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

@Composable
fun ChatStudioScreen(
    layoutMode: StudioLayoutMode,
    viewModel: ChatStudioViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Prism.ObsidianBg)
            .padding(horizontal = pad)
            .padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = TgkI18n.t("Chat", "Chat"),
                style = MaterialTheme.typography.headlineMedium,
                color = Prism.TextPrimary,
                fontWeight = FontWeight.Bold,
            )
            if (ui.activeBroadcastCount > 0) {
                PrismBadge(text = "LIVE", dot = Prism.BroadcastCrimson)
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            run {
                    item {
                        PrismGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            isHighlighted = ui.activeBroadcastCount > 0,
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (ui.activeBroadcastCount > 0) {
                                        TgkI18n.t("Chat connected", "Chat connected hai")
                                    } else {
                                        TgkI18n.t("Waiting for your live", "Aapke live ka intezaar")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (ui.activeBroadcastCount > 0) Prism.NeonLime else Prism.TextPrimary,
                                )
                                Text(
                                    text = if (ui.activeBroadcastCount > 0) {
                                        TgkI18n.t(
                                            "Listening to chat on ${ui.activeBroadcastCount} live broadcast(s).",
                                            "${ui.activeBroadcastCount} live broadcast ki chat sun rahe hain.",
                                        )
                                    } else {
                                        TgkI18n.t(
                                            "Go live (YouTube/Facebook) and chat shows up here. Twitch chat: add your channel in the Live screen's chat sheet.",
                                            "Live jao (YouTube/Facebook) to chat yahan dikhegi. Twitch chat: Live screen ki chat sheet me apna channel jodo.",
                                        )
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Prism.TextSecondary,
                                )
                                ui.interaction.chatChannels.forEach { ch ->
                                    val ok = ch.status.name.contains("CONNECTED", ignoreCase = true) &&
                                        !ch.status.name.contains("DISCONNECTED", ignoreCase = true)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        PrismBadge(
                                            text = ch.accountLabel.substringBefore(' ').uppercase(),
                                            dot = if (ok) Prism.NeonMint else Prism.TextSecondary,
                                        )
                                        Text(
                                            text = ch.status.name.replace('_', ' ').lowercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Prism.TextSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val style = ui.interaction.chatOverlayStyle
                        PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    TgkI18n.t("Chat overlay look", "Chat overlay ka look"),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Prism.TextPrimary,
                                )
                                Text(
                                    text = TgkI18n.t(
                                        "Message opacity ${(style.messageOpacity * 100).toInt()}%",
                                        "Message opacity ${(style.messageOpacity * 100).toInt()}%",
                                    ),
                                    style = MaterialTheme.typography.labelSmall.merge(Prism.Tabular),
                                    color = Prism.TextSecondary,
                                )
                                Slider(
                                    value = style.messageOpacity,
                                    onValueChange = { viewModel.updateChatOverlayStyle(style.copy(messageOpacity = it)) },
                                    valueRange = 0.2f..1.0f,
                                    colors = prismSliderColors(),
                                )
                            }
                        }
                    }

                    if (ui.interaction.chatMessages.isEmpty()) {
                        item {
                            Text(
                                text = TgkI18n.t("No messages yet.", "Abhi koi message nahi."),
                                style = MaterialTheme.typography.bodySmall,
                                color = Prism.TextSecondary,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }

                    items(ui.interaction.chatMessages, key = { it.id }) { msg ->
                        PrismGlassCard(modifier = Modifier.fillMaxWidth(), isHighlighted = msg.isHighlighted) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        PrismBadge(text = msg.platform.shortTag(), dot = null)
                                        Text(
                                            msg.authorName,
                                            color = Prism.NeonLime,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(msg.text, color = Prism.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                }
                                PrismPillChip(
                                    label = if (msg.isHighlighted) TgkI18n.t("Unpin", "Hatao") else TgkI18n.t("Pin", "Pin karo"),
                                    selected = msg.isHighlighted,
                                    onClick = { viewModel.toggleHighlightMessage(msg.id) },
                                )
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun prismSliderColors() = SliderDefaults.colors(
    thumbColor = Prism.NeonLime,
    activeTrackColor = Prism.NeonLime,
    inactiveTrackColor = Color(0xFF2A2E3F),
)
