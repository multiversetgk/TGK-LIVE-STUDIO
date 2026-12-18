package com.tgk.studio.domain.studio

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.model.OrientationProfile
import org.junit.Test

class StudioCompositionServicesTest {

    @Test
    fun `scene service creates, duplicates, renames, manages sources, saves profile, and switches live`() {
        val service = StudioSceneService(clockEpochMs = { 5_000L })

        val created = (service.createScene("Interview Desk", OrientationProfile.LANDSCAPE_16_9) as TgkResult.Success).data
        assertThat(service.state.value.scenes.any { it.id == created.id }).isTrue()

        val dup = (service.duplicateScene(created.id) as TgkResult.Success).data
        assertThat(dup.name).isEqualTo("Interview Desk (Copy)")

        service.renameScene(dup.id, "Post-Game Desk")
        val renamed = service.state.value.scenes.first { it.id == dup.id }
        assertThat(renamed.name).isEqualTo("Post-Game Desk")

        val addedSrc = (service.addSource(dup.id, "Sponsor PNG", SceneSourceKind.IMAGE_PNG_GIF) as TgkResult.Success).data
        assertThat(service.state.value.scenes.first { it.id == dup.id }.sources.any { it.id == addedSrc.id }).isTrue()

        service.removeSource(dup.id, addedSrc.id)
        assertThat(service.state.value.scenes.first { it.id == dup.id }.sources.any { it.id == addedSrc.id }).isFalse()

        val switched = service.switchActiveScene(dup.id)
        assertThat(switched).isInstanceOf(TgkResult.Success::class.java)
        assertThat(service.state.value.activeSceneId).isEqualTo(dup.id)

        val profile = (service.saveSceneProfile("Tournament Pack") as TgkResult.Success).data
        assertThat(service.state.value.savedProfiles).hasSize(1)
        assertThat(service.loadSceneProfile(profile.profileId)).isInstanceOf(TgkResult.Success::class.java)
    }

    @Test
    fun `overlay service clamps transforms, supports PNG and GIF layers, and reorders z-index`() {
        val service = StudioOverlayService()
        val gifLayer = OverlayLayerModel(
            id = "ov-gif-1",
            title = "Sub Alert GIF",
            mediaType = OverlayMediaType.ANIMATED_GIF,
            assetUri = "content://media/alerts/sub.gif",
            transition = OverlayTransitionType.SCALE_POP,
        )
        service.addLayer(gifLayer)
        assertThat(service.layers.value.last().id).isEqualTo("ov-gif-1")

        service.updateLayer("ov-gif-1") {
            it.copy(opacity = 1.8f, scale = 5.0f, rotationDegrees = 240f, positionXPercent = -10f)
        }
        val clamped = service.layers.value.first { it.id == "ov-gif-1" }
        assertThat(clamped.opacity).isEqualTo(1f)
        assertThat(clamped.scale).isEqualTo(2.5f)
        assertThat(clamped.rotationDegrees).isEqualTo(180f)
        assertThat(clamped.positionXPercent).isEqualTo(0f)

        // Move gifLayer down one z-index
        val before = service.layers.value.indexOfFirst { it.id == "ov-gif-1" }
        service.moveLayerOrder("ov-gif-1", -1)
        assertThat(service.layers.value.indexOfFirst { it.id == "ov-gif-1" }).isEqualTo(before - 1)
    }

    @Test
    fun `game screen layer stays at the bottom, cannot be deleted and may extend past the frame`() {
        val service = StudioOverlayService()
        assertThat(service.layers.value.first().id).isEqualTo(SCREEN_LAYER_ID)
        service.setEditingCanvas(OverlayCanvas.PORTRAIT)
        val portraitScreen = service.layers.value.first { it.id == SCREEN_LAYER_ID }
        // 16:9 game as a band across a 9:16 frame.
        assertThat(portraitScreen.widthPercent).isEqualTo(100f)
        assertThat(portraitScreen.heightPercent).isWithin(0.1f).of(31.64f)

        service.removeLayer(SCREEN_LAYER_ID)
        assertThat(service.layers.value.any { it.id == SCREEN_LAYER_ID }).isTrue()

        service.moveLayerOrder("ov-logo", -5)
        assertThat(service.layers.value.first().id).isEqualTo(SCREEN_LAYER_ID)

        service.updateLayer(SCREEN_LAYER_ID) { it.copy(positionXPercent = -150f) }
        assertThat(service.layers.value.first { it.id == SCREEN_LAYER_ID }.positionXPercent).isEqualTo(-150f)
    }

    @Test
    fun `overlay canvases are edited independently and copy converts sizes`() {
        val service = StudioOverlayService()
        val landscapeCount = service.layers.value.size
        service.setEditingCanvas(OverlayCanvas.PORTRAIT)
        service.addLayer(OverlayLayerModel(id = "p-only", title = "P", mediaType = OverlayMediaType.TEXT))
        assertThat(service.layouts.value.portrait.any { it.id == "p-only" }).isTrue()
        assertThat(service.layouts.value.landscape.any { it.id == "p-only" }).isFalse()
        service.setEditingCanvas(OverlayCanvas.LANDSCAPE)
        assertThat(service.layers.value).hasSize(landscapeCount)

        service.updateLayer("ov-logo") { it.copy(widthPercent = 10f, heightPercent = 10f, positionXPercent = 40f, positionYPercent = 40f) }
        var n = 0
        service.copyEditingLayoutToOtherCanvas { "copy-${n++}" }
        val copied = service.layouts.value.portrait.first { it.id == "ov-logo" }
        // Same centre, same pixel size: width grows by 16/9 (as % of the narrower frame), height shrinks by 9/16.
        assertThat(copied.widthPercent).isWithin(0.01f).of(10f * 1920f / 1080f)
        assertThat(copied.heightPercent).isWithin(0.01f).of(10f * 1080f / 1920f)
        assertThat(copied.positionXPercent + copied.widthPercent / 2f).isWithin(0.01f).of(45f)
    }

    @Test
    fun `overlay undo and redo restore layers and one drag is a single step`() {
        val service = StudioOverlayService()
        val startCount = service.layers.value.size
        assertThat(service.canUndo.value).isFalse()

        service.addLayer(OverlayLayerModel(id = "ov-x", title = "X", mediaType = OverlayMediaType.TEXT, textContent = "X"))
        assertThat(service.layers.value.size).isEqualTo(startCount + 1)
        assertThat(service.canUndo.value).isTrue()

        // A drag fires many updates in a row; they must share one undo step.
        repeat(20) { i -> service.updateLayer("ov-x") { it.copy(positionXPercent = 10f + i) } }
        assertThat(service.layers.value.first { it.id == "ov-x" }.positionXPercent).isEqualTo(29f)

        assertThat(service.undo()).isTrue()
        assertThat(service.layers.value.first { it.id == "ov-x" }.positionXPercent).isNotEqualTo(29f)
        assertThat(service.canRedo.value).isTrue()

        assertThat(service.undo()).isTrue()
        assertThat(service.layers.value.size).isEqualTo(startCount)

        assertThat(service.redo()).isTrue()
        assertThat(service.layers.value.size).isEqualTo(startCount + 1)

        // A new edit clears redo.
        service.removeLayer("ov-x")
        assertThat(service.canRedo.value).isFalse()
    }

    @Test
    fun `any layer including the game screen can be moved in front of or behind any other`() {
        val service = StudioOverlayService()
        service.addLayer(OverlayLayerModel(id = "ov-bg", title = "BG", mediaType = OverlayMediaType.IMAGE_PNG))
        // The new layer is on top; send it all the way behind the game screen.
        repeat(10) { service.moveLayerOrder("ov-bg", -1) }
        val ids = service.layers.value.map { it.id }
        assertThat(ids.first()).isEqualTo("ov-bg")
        assertThat(ids.indexOf("ov-bg")).isLessThan(ids.indexOf(SCREEN_LAYER_ID))

        // And the game screen can be raised above the logo again.
        repeat(10) { service.moveLayerOrder(SCREEN_LAYER_ID, 1) }
        assertThat(service.layers.value.last().id).isEqualTo(SCREEN_LAYER_ID)
    }

    @Test
    fun `restore loads saved layouts, keeps the screen layer and clears undo`() {
        val service = StudioOverlayService()
        service.addLayer(OverlayLayerModel(id = "tmp", title = "tmp", mediaType = OverlayMediaType.TEXT))
        val saved = OverlayLayerModel(id = "mine", title = "Mine", mediaType = OverlayMediaType.TEXT, textContent = "Hi")

        service.restore(listOf(saved), emptyList())

        val layouts = service.layouts.value
        assertThat(layouts.landscape.any { it.id == "mine" }).isTrue()
        assertThat(layouts.landscape.any { it.id == SCREEN_LAYER_ID }).isTrue()
        assertThat(layouts.portrait.any { it.id == SCREEN_LAYER_ID }).isTrue()
        assertThat(service.canUndo.value).isFalse()
    }
}
