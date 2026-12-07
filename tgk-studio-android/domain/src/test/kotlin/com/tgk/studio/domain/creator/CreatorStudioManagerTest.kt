package com.tgk.studio.domain.creator

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.model.OrientationProfile
import org.junit.Test

class CreatorStudioManagerTest {

    @Test
    fun `all 12 media source types and 7 presets instantiate with licensed assets and independent 16x9 and 9x16 scenes`() {
        assertThat(CreatorMediaSourceType.entries).hasSize(12)
        assertThat(CreatorStudioPresetId.entries).hasSize(7)
        assertThat(AnimatedTextStyle.entries).hasSize(6)

        val manager = CreatorStudioManager(clockEpochMs = { 1_700_000_000_000L })
        for (preset in CreatorStudioPresetId.entries) {
            val state = manager.applyPreset(preset)
            assertThat(state.activePreset).isEqualTo(preset)
            assertThat(state.scenes.any { it.orientation == OrientationProfile.LANDSCAPE_16_9 }).isTrue()
            assertThat(state.scenes.any { it.orientation == OrientationProfile.PORTRAIT_9_16 }).isTrue()
            assertThat(state.layers.all { it.license.commercialStreamingPermitted }).isTrue()
        }
    }

    @Test
    fun `locked layers reject edits, reordering, and deletion until unlocked`() {
        val manager = CreatorStudioManager()
        val targetId = manager.state.value.layers.first().id

        assertThat(manager.setLayerLocked(targetId, true)).isInstanceOf(TgkResult.Success::class.java)

        val editAttempt = manager.updateLayer(targetId) { it.copy(xPercent = 50f, widthPercent = 40f, heightPercent = 25f) }
        assertThat(editAttempt).isInstanceOf(TgkResult.Failure::class.java)
        assertThat((editAttempt as TgkResult.Failure).error.code).isEqualTo("LAYER_LOCKED")

        val reorderAttempt = manager.reorderLayer(targetId, 1)
        assertThat(reorderAttempt).isInstanceOf(TgkResult.Failure::class.java)

        val deleteAttempt = manager.removeLayer(targetId)
        assertThat(deleteAttempt).isInstanceOf(TgkResult.Failure::class.java)

        // Unlock and edit width/height/position/rotation cleanly
        manager.setLayerLocked(targetId, false)
        val unlockedEdit = manager.updateLayer(targetId) {
            it.copy(xPercent = 12f, yPercent = 15f, widthPercent = 34f, heightPercent = 20f, rotationDegrees = 15f)
        }
        assertThat(unlockedEdit).isInstanceOf(TgkResult.Success::class.java)
        val updated = (unlockedEdit as TgkResult.Success).data
        assertThat(updated.widthPercent).isEqualTo(34f)
        assertThat(updated.heightPercent).isEqualTo(20f)
        assertThat(updated.rotationDegrees).isEqualTo(15f)
    }

    @Test
    fun `source compatibility manager enforces Android 13 media permissions, HTTPS widget allowlist, and non-SSRF RTMP`() {
        val deniedPerms = LocalMediaPermissionState(androidApiLevel = 34)
        val localPng = CreatorOverlayLayer(
            id = "local-png",
            title = "Local Banner",
            sourceType = CreatorMediaSourceType.PNG,
            assetUri = "content://media/external/images/media/42",
            license = LicensedAssetCatalog.USER_SUPPLIED_MEDIA,
        )
        val deniedReport = SourceCompatibilityManager.evaluate(localPng, deniedPerms)
        assertThat(deniedReport.status).isEqualTo(CompatibilityStatus.PERMISSION_REQUIRED)
        assertThat(deniedReport.requiredPermission).isEqualTo("android.permission.READ_MEDIA_IMAGES")

        val grantedReport = SourceCompatibilityManager.evaluate(
            localPng,
            deniedPerms.copy(readMediaImages = true),
        )
        assertThat(grantedReport.status).isEqualTo(CompatibilityStatus.COMPATIBLE)

        val badWidget = CreatorOverlayLayer(
            id = "bad-widget",
            title = "Insecure Widget",
            sourceType = CreatorMediaSourceType.WEB_WIDGET,
            assetUri = "http://untrusted.example/overlay",
        )
        assertThat(SourceCompatibilityManager.evaluate(badWidget, deniedPerms).status)
            .isEqualTo(CompatibilityStatus.UNSUPPORTED)

        val goodWidget = badWidget.copy(assetUri = "https://streamelements.com/overlay/123")
        assertThat(SourceCompatibilityManager.evaluate(goodWidget, deniedPerms).status)
            .isEqualTo(CompatibilityStatus.DEGRADED_OPTIMIZED)

        val loopbackRtmp = CreatorOverlayLayer(
            id = "bad-rtmp",
            title = "Loopback Feed",
            sourceType = CreatorMediaSourceType.EXTERNAL_RTMP,
            assetUri = "rtmp://127.0.0.1:1935/live/secret",
        )
        assertThat(SourceCompatibilityManager.evaluate(loopbackRtmp, deniedPerms).status)
            .isEqualTo(CompatibilityStatus.UNSUPPORTED)
    }

    @Test
    fun `GIF and video memory optimizer downsamples heavy GIFs and assigns zero-copy SurfaceTexture to local videos`() {
        val heavyGif = CreatorOverlayLayer(
            id = "heavy-gif",
            title = "4K Reaction GIF",
            sourceType = CreatorMediaSourceType.GIF,
            estimatedWidthPx = 1920,
            estimatedHeightPx = 1080,
            gifFrameCount = 90,
            gifFps = 30,
        )
        val localVideo = CreatorOverlayLayer(
            id = "intro-mp4",
            title = "Intro Stinger Video",
            sourceType = CreatorMediaSourceType.LOCAL_VIDEO,
            estimatedWidthPx = 1920,
            estimatedHeightPx = 1080,
        )

        val plan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(listOf(heavyGif, localVideo), budgetMb = 64)
        assertThat(plan.withinBudget).isTrue()
        assertThat(plan.totalOptimizedMb).isLessThan(plan.totalRawMb)

        val gifDir = plan.directives.first { it.layerId == "heavy-gif" }
        assertThat(gifDir.downsampleScale).isLessThan(1f)
        assertThat(gifDir.cappedFps).isEqualTo(15)
        assertThat(gifDir.lruCacheMaxFrames).isEqualTo(16)

        val videoDir = plan.directives.first { it.layerId == "intro-mp4" }
        assertThat(videoDir.useZeroCopySurfaceTexture).isTrue()
    }

    @Test
    fun `source grouping, scene duplication, and JSON save-restore round-trip cleanly`() {
        val manager = CreatorStudioManager(clockEpochMs = { 1_700_000_000_123L })
        val sceneId = manager.state.value.activeLandscapeSceneId
        val groupRes = manager.groupLayersInScene(
            sceneId = sceneId,
            groupName = "HUD Elements",
            layerIds = manager.state.value.layers.take(2).map { it.id },
        )
        assertThat(groupRes).isInstanceOf(TgkResult.Success::class.java)
        val groupId = (groupRes as TgkResult.Success).data.id

        // Toggling group hides member layers
        manager.toggleGroupVisibility(sceneId, groupId)
        assertThat(manager.state.value.layers.take(2).all { !it.visible }).isTrue()

        val savedJson = manager.exportSnapshotJson()
        // Mutate state completely via another preset, then restore JSON snapshot
        manager.applyPreset(CreatorStudioPresetId.ENDING)
        assertThat(manager.state.value.activePreset).isEqualTo(CreatorStudioPresetId.ENDING)

        val restoreRes = manager.restoreSnapshotJson(savedJson)
        assertThat(restoreRes).isInstanceOf(TgkResult.Success::class.java)
        assertThat(manager.state.value.activeLandscapeSceneId).isEqualTo(sceneId)
        assertThat(manager.state.value.layers.take(2).all { !it.visible }).isTrue()
    }
}
