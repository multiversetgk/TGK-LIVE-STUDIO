package com.tgk.studio.domain.interaction

import com.tgk.studio.core.result.TgkResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VtuberAndInteractionManagerTest {

    @Test
    fun `voice-responsive PNGTuber physics opens mouth and bounces above threshold`() {
        val manager = VtuberAndInteractionManager()
        manager.onMicrophoneLevelSample(micLevelDbfs = -52f)
        assertFalse(manager.state.value.vtuber.voiceFrame.isSpeaking)
        assertEquals(0f, manager.state.value.vtuber.voiceFrame.mouthOpenFactor, 0.001f)

        manager.setExpression(AvatarExpression.HYPED)
        manager.onMicrophoneLevelSample(micLevelDbfs = -12f)
        val frame = manager.state.value.vtuber.voiceFrame
        assertTrue(frame.isSpeaking)
        assertTrue(frame.mouthOpenFactor > 0.5f)
        assertTrue(frame.bounceOffsetPx > 0f)
    }

    @Test
    fun `avatar transform clamps coordinates, scale, rotation, and opacity safely`() {
        val manager = VtuberAndInteractionManager()
        manager.updateAvatarTransform(
            AvatarTransform(
                x = 2.0f,
                y = -1.0f,
                scale = 9.0f,
                rotationDeg = 420f,
                flipHorizontal = true,
                opacity = 0.0f,
            ),
        )
        val t = manager.state.value.vtuber.transform
        assertEquals(0.95f, t.x, 0.001f)
        assertEquals(0.05f, t.y, 0.001f)
        assertEquals(2.5f, t.scale, 0.001f)
        assertEquals(180f, t.rotationDeg, 0.001f)
        assertEquals(0.1f, t.opacity, 0.001f)
        assertTrue(t.flipHorizontal)
    }

    @Test
    fun `expandable 3D avatar stub adapter reports unavailable honestly without faking 3D`() {
        val stub = Expandable3DAvatarStubAdapter()
        assertFalse(stub.isRuntimeAvailable)
        assertTrue(Avatar3DRigFormat.VRM_1_0 in stub.supportedFormats)
        val loadRes = stub.loadModel("content://avatar.vrm", Avatar3DRigFormat.VRM_1_0)
        assertTrue(loadRes is TgkResult.Failure)
    }

    @Test
    fun `unified chat starts completely empty with zero fabricated viewer messages and enforces moderation permissions`() {
        val manager = VtuberAndInteractionManager()
        assertTrue(manager.state.value.chatMessages.isEmpty())
        assertNull(manager.state.value.highlightedMessage)

        // Moderation must fail honestly while disconnected
        val offlineCheck = manager.validateModerationPermission(
            ChatPlatformSource.YOUTUBE,
            ChatModerationAction.TIMEOUT_USER_300S,
        )
        assertTrue(offlineCheck is TgkResult.Failure)

        // Once connected via official API, verified messages can be highlighted and moderated within platform permissions
        manager.updateChatChannelState(
            PlatformChatChannelState(
                platform = ChatPlatformSource.YOUTUBE,
                accountLabel = "YouTube Primary",
                liveResourceId = "Cg0KC1lUX0xJVkVfQ0hBVA",
                status = ChatConnectionStatus.CONNECTED,
                supportedModerationActions = setOf(
                    ChatModerationAction.DELETE_MESSAGE,
                    ChatModerationAction.TIMEOUT_USER_300S,
                    ChatModerationAction.BAN_USER,
                ),
                statusMessage = "Connected to liveChatId.",
            ),
        )
        assertTrue(
            manager.validateModerationPermission(
                ChatPlatformSource.YOUTUBE,
                ChatModerationAction.DELETE_MESSAGE,
            ) is TgkResult.Success,
        )
        assertTrue(
            manager.validateModerationPermission(
                ChatPlatformSource.YOUTUBE,
                ChatModerationAction.HIDE_COMMENT,
            ) is TgkResult.Failure,
        )

        val verifiedApiMessage = UnifiedChatMessage(
            id = "yt-msg-1",
            platform = ChatPlatformSource.YOUTUBE,
            platformAccountId = "acc-1",
            authorName = "VerifiedChannelUser",
            authorChannelOrUserId = "UC12345",
            text = "API payload test",
            publishedAtIso = "2026-12-04T01:00:00Z",
            publishedAtEpochMs = 1_796_374_800_000L,
        )
        manager.ingestVerifiedPlatformMessages(listOf(verifiedApiMessage))
        manager.toggleHighlightMessage("yt-msg-1")
        assertEquals("yt-msg-1", manager.state.value.highlightedMessage?.id)
    }

    @Test
    fun `live effects manager toggles filters, background effects, stickers, TGK effects, reactions, and text templates`() {
        val manager = VtuberAndInteractionManager()
        manager.setCameraFilter(CameraFilterPreset.CYBER_NEON, 0.85f)
        manager.setBackgroundEffect(BackgroundEffectMode.TGK_GRID_STAGE)
        manager.toggleSticker("stk-bolt")
        manager.toggleCustomTgkEffect(CustomTgkEffectId.TGK_AUDIO_REACTIVE_RING)
        manager.triggerAnimatedReaction(AnimatedReactionType.HYPE_BURST, nowMs = 10_000L)
        manager.updateAnimatedTextTemplate(
            AnimatedTextTemplateState(
                templateId = AnimatedTextTemplateId.HYPE_BANNER,
                headline = "TOURNAMENT FINALS",
                subtext = "Live on YouTube & Facebook",
                visible = true,
            ),
        )

        val fx = manager.state.value.effects
        assertEquals(CameraFilterPreset.CYBER_NEON, fx.cameraFilter)
        assertEquals(BackgroundEffectMode.TGK_GRID_STAGE, fx.backgroundEffect)
        assertTrue(fx.stickers.first { it.id == "stk-bolt" }.active)
        assertTrue(CustomTgkEffectId.TGK_AUDIO_REACTIVE_RING in fx.activeCustomTgkEffects)
        assertEquals(1, fx.activeReactions.size)
        assertTrue(fx.textTemplate.visible)
    }
}
