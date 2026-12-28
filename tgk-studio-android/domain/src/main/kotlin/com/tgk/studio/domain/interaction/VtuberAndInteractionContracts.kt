package com.tgk.studio.domain.interaction

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/* ──────────────────────────── VTUBER STUDIO ──────────────────────────── */

enum class VtuberAvatarMode {
    STATIC_2D_PNG,
    PNG_TUBER_VOICE_REACTIVE,
    ANIMATED_GIF,
    EXPANDABLE_3D_RIG,
}

enum class AvatarExpression(val displayName: String) {
    NEUTRAL("Neutral"),
    HAPPY("Happy"),
    HYPED("Hyped"),
    SURPRISED("Surprised"),
    FOCUSED("Focused"),
    SLEEPY("Sleepy"),
}

enum class VtuberBackgroundMode {
    TRANSPARENT_OVERLAY,
    SOLID_COLOR,
    CHROMA_GREEN,
    CHROMA_BLUE,
    STUDIO_ROOM,
    CUSTOM_IMAGE,
}

enum class Avatar3DRigFormat {
    VRM_0_X,
    VRM_1_0,
    GLTF_2_0,
    LIVE2D_CUBISM,
}

data class AvatarTransform(
    val x: Float = 0.5f,
    val y: Float = 0.56f,
    val scale: Float = 1.0f,
    val rotationDeg: Float = 0f,
    val flipHorizontal: Boolean = false,
    val opacity: Float = 1.0f,
) {
    fun clamped(): AvatarTransform = copy(
        x = x.coerceIn(0.05f, 0.95f),
        y = y.coerceIn(0.05f, 0.95f),
        scale = scale.coerceIn(0.25f, 2.5f),
        rotationDeg = rotationDeg.coerceIn(-180f, 180f),
        opacity = opacity.coerceIn(0.1f, 1.0f),
    )
}

data class PngTuberRigSlots(
    val idleClosedMouthUri: String? = null,
    val talkingOpenMouthUri: String? = null,
    val blinkClosedEyesUri: String? = null,
    val talkingBlinkUri: String? = null,
    val voiceActivationThresholdDb: Float = -34f,
    val bounceAmplitudeDp: Float = 14f,
    val blinkIntervalMs: Long = 3_800L,
)

data class VoiceReactiveFrame(
    val isSpeaking: Boolean,
    val mouthOpenFactor: Float,
    val bounceOffsetPx: Float,
    val scaleSquashY: Float,
    val headTiltDeg: Float,
)

data class BlendshapeFrame(
    val timestampMs: Long,
    val jawOpen: Float = 0f,
    val eyeBlinkLeft: Float = 0f,
    val eyeBlinkRight: Float = 0f,
    val mouthSmile: Float = 0f,
    val headYawDeg: Float = 0f,
    val headPitchDeg: Float = 0f,
    val headRollDeg: Float = 0f,
)

/**
 * Expandable 3D Avatar Architecture contract.
 * Keeps VRM / glTF 2.0 / Live2D / ARKit-compatible blendshape renderers cleanly decoupled
 * from the 2D PNG, PNGTuber, and Animated GIF OpenGL ES pipeline.
 */
interface Avatar3DRigAdapter {
    val adapterId: String
    val supportedFormats: Set<Avatar3DRigFormat>
    val isRuntimeAvailable: Boolean
    val runtimeNotice: String

    fun loadModel(assetUri: String, format: Avatar3DRigFormat): TgkResult<Unit>
    fun applyBlendshapes(frame: BlendshapeFrame)
    fun renderToGlTexture(textureId: Int, width: Int, height: Int): Boolean
    fun release()
}

/**
 * Honest default 3D adapter when no optional Filament/VRM native engine plugin is linked.
 * Never claims 3D rendering is active without a linked native renderer.
 */
class Expandable3DAvatarStubAdapter : Avatar3DRigAdapter {
    override val adapterId: String = "tgk-expandable-3d-vrm-gltf-slot"
    override val supportedFormats: Set<Avatar3DRigFormat> = setOf(
        Avatar3DRigFormat.VRM_0_X,
        Avatar3DRigFormat.VRM_1_0,
        Avatar3DRigFormat.GLTF_2_0,
        Avatar3DRigFormat.LIVE2D_CUBISM,
    )
    override val isRuntimeAvailable: Boolean = false
    override val runtimeNotice: String =
        "3D Avatar Architecture ready (VRM 1.0 / glTF 2.0 / Blendshape interface). Attach an optional native Filament or VRM module to activate live 3D rendering."

    override fun loadModel(assetUri: String, format: Avatar3DRigFormat): TgkResult<Unit> {
        return TgkResult.Failure(
            TgkError.Hardware(
                code = "AVATAR_3D_MODULE_NOT_LINKED",
                userMessage = runtimeNotice,
            ),
        )
    }

    override fun applyBlendshapes(frame: BlendshapeFrame) = Unit
    override fun renderToGlTexture(textureId: Int, width: Int, height: Int): Boolean = false
    override fun release() = Unit
}

object VoiceResponsiveAvatarPhysics {
    fun evaluateVoiceFrame(
        micLevelDbfs: Float,
        thresholdDb: Float,
        previousBouncePx: Float,
        bounceAmplitudeDp: Float,
        isBlinking: Boolean,
        expression: AvatarExpression,
    ): VoiceReactiveFrame {
        val speaking = micLevelDbfs >= thresholdDb
        val normalizedEnergy = if (!speaking) {
            0f
        } else {
            ((micLevelDbfs - thresholdDb) / (0f - thresholdDb).coerceAtLeast(6f)).coerceIn(0f, 1f)
        }
        val targetBounce = if (speaking) {
            bounceAmplitudeDp.coerceIn(0f, 36f) * (0.4f + 0.6f * normalizedEnergy)
        } else {
            0f
        }
        val smoothedBounce = previousBouncePx + (targetBounce - previousBouncePx) * 0.42f
        val mouthOpen = if (speaking) (0.25f + 0.75f * normalizedEnergy).coerceIn(0f, 1f) else 0f
        val squashY = if (speaking) 1.0f + normalizedEnergy * 0.045f else 1.0f
        val exprTilt = when (expression) {
            AvatarExpression.HAPPY -> 3.0f
            AvatarExpression.HYPED -> -4.5f
            AvatarExpression.SURPRISED -> 1.5f
            AvatarExpression.FOCUSED -> -1.5f
            AvatarExpression.SLEEPY -> 5.0f
            AvatarExpression.NEUTRAL -> 0f
        }
        val tilt = exprTilt + if (speaking && !isBlinking) normalizedEnergy * 2.5f else 0f
        return VoiceReactiveFrame(
            isSpeaking = speaking,
            mouthOpenFactor = mouthOpen,
            bounceOffsetPx = abs(smoothedBounce),
            scaleSquashY = squashY,
            headTiltDeg = tilt.coerceIn(-15f, 15f),
        )
    }
}

data class VtuberAvatarState(
    val enabled: Boolean = true,
    val mode: VtuberAvatarMode = VtuberAvatarMode.PNG_TUBER_VOICE_REACTIVE,
    val activeExpression: AvatarExpression = AvatarExpression.NEUTRAL,
    val staticPngUri: String? = null,
    val pngTuberSlots: PngTuberRigSlots = PngTuberRigSlots(),
    val gifAssetUri: String? = null,
    val gifMaxFps: Int = 24,
    val expressionAssetOverrides: Map<AvatarExpression, String> = emptyMap(),
    val backgroundMode: VtuberBackgroundMode = VtuberBackgroundMode.STUDIO_ROOM,
    val backgroundColorHex: String = "#0B0E14",
    val customBackgroundUri: String? = null,
    val transform: AvatarTransform = AvatarTransform(),
    val voiceFrame: VoiceReactiveFrame = VoiceReactiveFrame(false, 0f, 0f, 1f, 0f),
    val threeDAdapterAvailable: Boolean = false,
    val threeDAdapterNotice: String = Expandable3DAvatarStubAdapter().runtimeNotice,
)

/* ─────────────────────────── UNIFIED LIVE CHAT ─────────────────────────── */

enum class ChatPlatformSource {
    YOUTUBE,
    FACEBOOK_LIVE,
    TWITCH,
    ;

    /** Two-letter tag shown next to a chat line. */
    fun shortTag(): String = when (this) {
        YOUTUBE -> "YT"
        FACEBOOK_LIVE -> "FB"
        TWITCH -> "TW"
    }
}

enum class ChatModerationAction {
    DELETE_MESSAGE,
    TIMEOUT_USER_300S,
    BAN_USER,
    HIDE_COMMENT,
}

enum class ChatConnectionStatus {
    OFFLINE,
    CONNECTING,
    CONNECTED,
    PERMISSION_REQUIRED,
    ERROR,
}

data class UnifiedChatMessage(
    val id: String,
    val platform: ChatPlatformSource,
    val platformAccountId: String,
    val authorName: String,
    val authorChannelOrUserId: String,
    val text: String,
    val publishedAtIso: String,
    val publishedAtEpochMs: Long,
    val isModerator: Boolean = false,
    val isMemberOrSupporter: Boolean = false,
    val isOwner: Boolean = false,
    val isHighlighted: Boolean = false,
    val isRemovedByModeration: Boolean = false,
    /** Exact channel/page name this message arrived from (e.g. "TGK Retro" or "TGK Gaming · 9:16"). */
    val sourceChannelName: String = "",
) {
    /** Compact label showing both platform and exact channel name so multi-channel chats are unmistakable. */
    fun sourceBadgeLabel(): String =
        if (sourceChannelName.isNotBlank()) "${platform.shortTag()} · $sourceChannelName" else platform.shortTag()
}

data class ChatOverlayStyle(
    val enabled: Boolean = true,
    val messageOpacity: Float = 0.88f,
    val fontFamily: String = "Plus Jakarta Sans",
    val fontSizeSp: Int = 15,
    val textColorHex: String = "#F8FAFC",
    val authorAccentHex: String = "#00E5FF",
    val backgroundColorHex: String = "#0B0E14",
    val highlightBorderHex: String = "#8B5CF6",
    val maxVisibleMessages: Int = 6,
    val showPlatformBadges: Boolean = true,
    val alignRight: Boolean = false,
) {
    fun clamped(): ChatOverlayStyle = copy(
        messageOpacity = messageOpacity.coerceIn(0.2f, 1.0f),
        fontSizeSp = fontSizeSp.coerceIn(11, 26),
        maxVisibleMessages = maxVisibleMessages.coerceIn(2, 12),
    )
}

data class PlatformChatChannelState(
    val platform: ChatPlatformSource,
    val accountLabel: String,
    val liveResourceId: String?,
    val status: ChatConnectionStatus,
    val supportedModerationActions: Set<ChatModerationAction>,
    val statusMessage: String,
)

data class ChatStreamPage(
    val messages: List<UnifiedChatMessage>,
    val nextPageToken: String?,
)

data class ChatPollPage(
    val messages: List<UnifiedChatMessage>,
    val nextPageToken: String?,
    val pollingIntervalMillis: Long,
)

/**
 * Official Live Chat provider contract implemented strictly via official APIs
 * (YouTube Data API v3 liveChatMessages / liveChatBans & Meta Graph API /{live-video-id}/comments).
 * Implementations must NEVER fabricate or simulate real viewer messages.
 */
interface LiveChatPlatformProvider {
    val platform: ChatPlatformSource

    suspend fun pollMessages(
        accessToken: String,
        liveResourceId: String,
        pageToken: String? = null,
    ): TgkResult<ChatPollPage>

    /**
     * Optional push-style chat: keeps one connection open and calls [onPage] as soon as the
     * platform delivers messages. Returns when the platform closes the stream (the caller
     * reconnects with the last page token). Default: not supported (caller polls instead).
     */
    suspend fun streamMessages(
        accessToken: String,
        liveResourceId: String,
        pageToken: String?,
        onPage: suspend (ChatStreamPage) -> Unit,
    ): TgkResult<Unit> = TgkResult.Failure(
        TgkError.Validation(
            code = "CHAT_STREAM_UNSUPPORTED",
            userMessage = "Streaming chat is not supported for this platform.",
            field = "stream",
        ),
    )

    suspend fun moderateMessage(
        accessToken: String,
        liveResourceId: String,
        message: UnifiedChatMessage,
        action: ChatModerationAction,
    ): TgkResult<Unit>
}

/* ─────────────────────────── LIVE EFFECTS STUDIO ─────────────────────────── */

enum class CameraFilterPreset(val displayName: String) {
    NONE("Natural (Off)"),
    CINEMATIC_TEAL_ORANGE("Cinematic Teal & Orange"),
    CYBER_NEON("TGK Cyber Neon"),
    NOIR_MONOCHROME("Broadcast Noir"),
    WARM_STUDIO("Warm Key Light"),
    VIVID_GAMING("Vivid Esports"),
    SOFT_PORTRAIT("Soft Portrait Glow"),
}

enum class BackgroundEffectMode(val displayName: String) {
    NONE("Original Background"),
    STUDIO_BLUR("Studio Depth Blur"),
    BOKEH_DEPTH("Cinematic Bokeh"),
    CHROMA_GREEN_KEY("Chroma Key (Green)"),
    CUSTOM_IMAGE_REPLACE("Custom Studio Image"),
    TGK_GRID_STAGE("TGK Horizon Grid Stage"),
}

enum class AnimatedReactionType(val displayName: String) {
    HYPE_BURST("Hype Burst"),
    GG_WAVE("GG Wave"),
    APPLAUSE_SPARKS("Applause Sparks"),
    SHIELD_PULSE("TGK Shield Pulse"),
    STAR_SHOWER("Star Shower"),
}

enum class CustomTgkEffectId(val displayName: String) {
    TGK_HOLO_SCANLINE("TGK Holo Scanline"),
    TGK_CHROMA_EDGE("TGK Chroma Rim Edge"),
    TGK_BROADCAST_FRAME("TGK Live Broadcast Frame"),
    TGK_AUDIO_REACTIVE_RING("TGK Audio-Reactive Halo"),
}

enum class AnimatedTextTemplateId(val displayName: String) {
    HYPE_BANNER("Hype Stream Banner"),
    BREAKING_NEWS_TICKER("Live News Ticker"),
    GOAL_PROGRESS_CARD("Stream Goal Tracker"),
    CREATOR_LOWER_THIRD("Creator Lower Third"),
    COUNTDOWN_SLATE("Starting Countdown Slate"),
    SHOUTOUT_POPUP("Creator Shoutout Card"),
}

data class AnimatedStickerLayer(
    val id: String,
    val stickerKey: String,
    val label: String,
    val x: Float = 0.82f,
    val y: Float = 0.22f,
    val scale: Float = 1.0f,
    val loop: Boolean = true,
    val active: Boolean = true,
)

data class ActiveReactionBurst(
    val id: String,
    val type: AnimatedReactionType,
    val triggeredAtMs: Long,
    val durationMs: Long = 2_400L,
)

data class AnimatedTextTemplateState(
    val templateId: AnimatedTextTemplateId = AnimatedTextTemplateId.CREATOR_LOWER_THIRD,
    val headline: String = "TGK STUDIO LIVE",
    val subtext: String = "Interactive Broadcast · Multi-Platform 1080p60",
    val accentHex: String = "#00E5FF",
    val visible: Boolean = false,
)

data class LiveEffectsState(
    val cameraFilter: CameraFilterPreset = CameraFilterPreset.NONE,
    val cameraFilterIntensity: Float = 0.75f,
    val backgroundEffect: BackgroundEffectMode = BackgroundEffectMode.NONE,
    val stickers: List<AnimatedStickerLayer> = defaultStickers(),
    val activeCustomTgkEffects: Set<CustomTgkEffectId> = emptySet(),
    val activeReactions: List<ActiveReactionBurst> = emptyList(),
    val textTemplate: AnimatedTextTemplateState = AnimatedTextTemplateState(),
) {
    companion object {
        fun defaultStickers(): List<AnimatedStickerLayer> = listOf(
            AnimatedStickerLayer("stk-bolt", "tgk_bolt", "TGK Neon Bolt", 0.84f, 0.18f, 1.0f, true, false),
            AnimatedStickerLayer("stk-crown", "victory_crown", "Victory Crown", 0.50f, 0.14f, 1.0f, true, false),
            AnimatedStickerLayer("stk-onair", "on_air_pulse", "On-Air Pulse", 0.14f, 0.14f, 0.9f, true, false),
            AnimatedStickerLayer("stk-gg", "gg_spark", "GG Spark", 0.82f, 0.78f, 1.0f, true, false),
        )
    }
}

data class VtuberAndInteractionState(
    val vtuber: VtuberAvatarState = VtuberAvatarState(),
    val chatMessages: List<UnifiedChatMessage> = emptyList(),
    val highlightedMessageId: String? = null,
    val chatOverlayStyle: ChatOverlayStyle = ChatOverlayStyle(),
    val chatChannels: List<PlatformChatChannelState> = defaultChatChannels(),
    val slowModeSeconds: Int = 0,
    val autoHideUrls: Boolean = true,
    val effects: LiveEffectsState = LiveEffectsState(),
    val lastModerationNotice: String? = null,
) {
    val highlightedMessage: UnifiedChatMessage?
        get() = chatMessages.firstOrNull { it.id == highlightedMessageId && !it.isRemovedByModeration }

    companion object {
        fun defaultChatChannels(): List<PlatformChatChannelState> = listOf(
            PlatformChatChannelState(
                platform = ChatPlatformSource.YOUTUBE,
                accountLabel = "YouTube Live Chat API v3",
                liveResourceId = null,
                status = ChatConnectionStatus.OFFLINE,
                supportedModerationActions = setOf(
                    ChatModerationAction.DELETE_MESSAGE,
                    ChatModerationAction.TIMEOUT_USER_300S,
                    ChatModerationAction.BAN_USER,
                ),
                statusMessage = "Awaiting active YouTube broadcast liveChatId. Official OAuth 2.0 PKCE required.",
            ),
            PlatformChatChannelState(
                platform = ChatPlatformSource.FACEBOOK_LIVE,
                accountLabel = "Meta Graph Live Comments API",
                liveResourceId = null,
                status = ChatConnectionStatus.PERMISSION_REQUIRED,
                supportedModerationActions = setOf(
                    ChatModerationAction.HIDE_COMMENT,
                    ChatModerationAction.DELETE_MESSAGE,
                ),
                statusMessage = "Requires Meta App Review (`pages_read_engagement`, `pages_manage_engagement`) and an active Page Live Video ID.",
            ),
        )
    }
}

@Singleton
class VtuberAndInteractionManager @Inject constructor() {
    private var threeDAdapter: Avatar3DRigAdapter = Expandable3DAvatarStubAdapter()

    private val _state = MutableStateFlow(
        VtuberAndInteractionState(
            vtuber = VtuberAvatarState(
                threeDAdapterAvailable = threeDAdapter.isRuntimeAvailable,
                threeDAdapterNotice = threeDAdapter.runtimeNotice,
            ),
        ),
    )
    val state: StateFlow<VtuberAndInteractionState> = _state.asStateFlow()

    fun register3DAvatarAdapter(adapter: Avatar3DRigAdapter) {
        threeDAdapter = adapter
        _state.update { cur ->
            cur.copy(
                vtuber = cur.vtuber.copy(
                    threeDAdapterAvailable = adapter.isRuntimeAvailable,
                    threeDAdapterNotice = adapter.runtimeNotice,
                ),
            )
        }
    }

    fun setAvatarMode(mode: VtuberAvatarMode) {
        _state.update { it.copy(vtuber = it.vtuber.copy(mode = mode)) }
    }

    fun setExpression(expression: AvatarExpression) {
        _state.update { it.copy(vtuber = it.vtuber.copy(activeExpression = expression)) }
    }

    fun setBackground(mode: VtuberBackgroundMode, colorHex: String? = null, customUri: String? = null) {
        _state.update { cur ->
            cur.copy(
                vtuber = cur.vtuber.copy(
                    backgroundMode = mode,
                    backgroundColorHex = colorHex ?: cur.vtuber.backgroundColorHex,
                    customBackgroundUri = customUri ?: cur.vtuber.customBackgroundUri,
                ),
            )
        }
    }

    fun updateAvatarTransform(transform: AvatarTransform) {
        _state.update { cur ->
            cur.copy(vtuber = cur.vtuber.copy(transform = transform.clamped()))
        }
    }

    fun updatePngTuberSlots(slots: PngTuberRigSlots) {
        _state.update { cur ->
            cur.copy(vtuber = cur.vtuber.copy(pngTuberSlots = slots))
        }
    }

    fun setGifAvatar(uri: String?, maxFps: Int = 24) {
        _state.update { cur ->
            cur.copy(
                vtuber = cur.vtuber.copy(
                    gifAssetUri = uri,
                    gifMaxFps = maxFps.coerceIn(8, 30),
                ),
            )
        }
    }

    fun onMicrophoneLevelSample(micLevelDbfs: Float, isBlinking: Boolean = false) {
        _state.update { cur ->
            val v = cur.vtuber
            val frame = VoiceResponsiveAvatarPhysics.evaluateVoiceFrame(
                micLevelDbfs = micLevelDbfs,
                thresholdDb = v.pngTuberSlots.voiceActivationThresholdDb,
                previousBouncePx = v.voiceFrame.bounceOffsetPx,
                bounceAmplitudeDp = v.pngTuberSlots.bounceAmplitudeDp,
                isBlinking = isBlinking,
                expression = v.activeExpression,
            )
            cur.copy(vtuber = v.copy(voiceFrame = frame))
        }
    }

    /**
     * Ingests ONLY verified messages returned by an official platform API provider.
     * Deduplicates by message ID and sorts chronologically.
     */
    fun ingestVerifiedPlatformMessages(messages: List<UnifiedChatMessage>) {
        if (messages.isEmpty()) return
        _state.update { cur ->
            val merged = (cur.chatMessages + messages)
                .associateBy { it.id }
                .values
                .sortedBy { it.publishedAtEpochMs }
                .takeLast(200)
            cur.copy(chatMessages = merged)
        }
    }

    fun clearChatMessages() {
        _state.update { it.copy(chatMessages = emptyList(), highlightedMessageId = null) }
    }

    fun toggleHighlightMessage(messageId: String) {
        _state.update { cur ->
            val exists = cur.chatMessages.any { it.id == messageId && !it.isRemovedByModeration }
            if (!exists) return@update cur
            val nextHighlight = if (cur.highlightedMessageId == messageId) null else messageId
            cur.copy(
                highlightedMessageId = nextHighlight,
                chatMessages = cur.chatMessages.map { m ->
                    m.copy(isHighlighted = m.id == nextHighlight)
                },
            )
        }
    }

    /** Hides a message from the on-video chat and the live feed (it is not deleted on the platform). */
    fun hideMessageLocally(messageId: String) {
        _state.update { cur ->
            cur.copy(
                highlightedMessageId = if (cur.highlightedMessageId == messageId) null else cur.highlightedMessageId,
                chatMessages = cur.chatMessages.map {
                    if (it.id == messageId) it.copy(isRemovedByModeration = true, isHighlighted = false) else it
                },
            )
        }
    }

    fun updateChatOverlayStyle(style: ChatOverlayStyle) {
        _state.update { cur ->
            cur.copy(chatOverlayStyle = style.clamped())
        }
    }

    fun validateModerationPermission(
        platform: ChatPlatformSource,
        action: ChatModerationAction,
    ): TgkResult<Unit> {
        val channel = _state.value.chatChannels.firstOrNull { it.platform == platform }
            ?: return TgkResult.Failure(
                TgkError.Validation("CHAT_PLATFORM_UNKNOWN", "Chat platform is not configured.", field = "platform"),
            )
        if (channel.status != ChatConnectionStatus.CONNECTED) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "CHAT_NOT_CONNECTED",
                    userMessage = "${channel.accountLabel} is not connected to an active authorized live session.",
                ),
            )
        }
        if (action !in channel.supportedModerationActions) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "MODERATION_UNSUPPORTED",
                    userMessage = "$action is not supported by ${channel.accountLabel}.",
                    field = "action",
                ),
            )
        }
        return TgkResult.Success(Unit)
    }

    fun updateChatChannelState(updated: PlatformChatChannelState) {
        _state.update { cur ->
            val rest = cur.chatChannels.filterNot { it.platform == updated.platform }
            cur.copy(chatChannels = (rest + updated).sortedBy { it.platform.ordinal })
        }
    }

    fun setCameraFilter(preset: CameraFilterPreset, intensity: Float = 0.75f) {
        _state.update { cur ->
            cur.copy(
                effects = cur.effects.copy(
                    cameraFilter = preset,
                    cameraFilterIntensity = intensity.coerceIn(0f, 1f),
                ),
            )
        }
    }

    fun setBackgroundEffect(mode: BackgroundEffectMode) {
        _state.update { cur ->
            cur.copy(effects = cur.effects.copy(backgroundEffect = mode))
        }
    }

    fun toggleSticker(stickerId: String) {
        _state.update { cur ->
            cur.copy(
                effects = cur.effects.copy(
                    stickers = cur.effects.stickers.map { s ->
                        if (s.id == stickerId) s.copy(active = !s.active) else s
                    },
                ),
            )
        }
    }

    fun toggleCustomTgkEffect(effectId: CustomTgkEffectId) {
        _state.update { cur ->
            val next = if (effectId in cur.effects.activeCustomTgkEffects) {
                cur.effects.activeCustomTgkEffects - effectId
            } else {
                cur.effects.activeCustomTgkEffects + effectId
            }
            cur.copy(effects = cur.effects.copy(activeCustomTgkEffects = next))
        }
    }

    fun triggerAnimatedReaction(type: AnimatedReactionType, nowMs: Long = System.currentTimeMillis()) {
        _state.update { cur ->
            val fresh = ActiveReactionBurst(
                id = "react-${type.name}-$nowMs",
                type = type,
                triggeredAtMs = nowMs,
            )
            val active = (cur.effects.activeReactions + fresh)
                .filter { nowMs - it.triggeredAtMs <= it.durationMs }
                .takeLast(6)
            cur.copy(effects = cur.effects.copy(activeReactions = active))
        }
    }

    fun updateAnimatedTextTemplate(template: AnimatedTextTemplateState) {
        _state.update { cur ->
            cur.copy(effects = cur.effects.copy(textTemplate = template))
        }
    }
}
