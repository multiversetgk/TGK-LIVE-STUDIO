package com.tgk.studio.domain.studio

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.model.OrientationProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

enum class SceneSourceKind {
    CAMERA_FRONT,
    CAMERA_BACK,
    SCREEN_CAPTURE,
    IMAGE_PNG_GIF,
    TEXT_LAYER,
    AUDIO_BUS,
    COLOR_SLATE,
}

data class SceneSourceItem(
    val id: String,
    val label: String,
    val kind: SceneSourceKind,
    val visible: Boolean = true,
)

data class StudioSceneModel(
    val id: String,
    val name: String,
    val orientation: OrientationProfile,
    val sources: List<SceneSourceItem>,
)

data class SavedSceneProfile(
    val profileId: String,
    val profileName: String,
    val scenes: List<StudioSceneModel>,
    val activeSceneId: String,
    val savedAtEpochMs: Long,
)

data class SceneWorkspaceState(
    val scenes: List<StudioSceneModel> = defaultScenes(),
    val activeSceneId: String = "sc-main-cam",
    val savedProfiles: List<SavedSceneProfile> = emptyList(),
) {
    val activeScene: StudioSceneModel
        get() = scenes.firstOrNull { it.id == activeSceneId } ?: scenes.first()

    companion object {
        fun defaultScenes(): List<StudioSceneModel> = listOf(
            StudioSceneModel(
                id = "sc-main-cam",
                name = "Main Camera 16:9",
                orientation = OrientationProfile.LANDSCAPE_16_9,
                sources = listOf(
                    SceneSourceItem("src-cam-1", "Primary Camera", SceneSourceKind.CAMERA_FRONT),
                    SceneSourceItem("src-mic-1", "Microphone Bus", SceneSourceKind.AUDIO_BUS),
                ),
            ),
            StudioSceneModel(
                id = "sc-gameplay",
                name = "Gameplay + Facecam",
                orientation = OrientationProfile.LANDSCAPE_16_9,
                sources = listOf(
                    SceneSourceItem("src-screen-1", "MediaProjection Screen", SceneSourceKind.SCREEN_CAPTURE),
                    SceneSourceItem("src-cam-pip", "Facecam PiP", SceneSourceKind.CAMERA_FRONT),
                ),
            ),
            StudioSceneModel(
                id = "sc-vertical",
                name = "Vertical Live 9:16",
                orientation = OrientationProfile.PORTRAIT_9_16,
                sources = listOf(
                    SceneSourceItem("src-cam-vert", "Portrait Camera", SceneSourceKind.CAMERA_FRONT),
                ),
            ),
        )
    }
}

/**
 * Shared application service coordinating live scene creation, duplication, renaming,
 * source attachment/removal, profile persistence, and live switching across Live Studio & Scene Editor.
 */
class StudioSceneService(
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    private val _state = MutableStateFlow(SceneWorkspaceState())
    val state: StateFlow<SceneWorkspaceState> = _state.asStateFlow()

    fun createScene(name: String, orientation: OrientationProfile): TgkResult<StudioSceneModel> {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation("SCENE_NAME_BLANK", "Scene name must not be blank.", "name"),
            )
        }
        val created = StudioSceneModel(
            id = "sc-${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            orientation = orientation,
            sources = listOf(
                SceneSourceItem(
                    id = "src-${UUID.randomUUID().toString().take(6)}",
                    label = "Primary Camera",
                    kind = SceneSourceKind.CAMERA_FRONT,
                ),
            ),
        )
        _state.update { it.copy(scenes = it.scenes + created) }
        return TgkResult.Success(created)
    }

    fun duplicateScene(sceneId: String): TgkResult<StudioSceneModel> {
        val source = _state.value.scenes.firstOrNull { it.id == sceneId }
            ?: return TgkResult.Failure(
                TgkError.Validation("SCENE_NOT_FOUND", "Scene '$sceneId' not found.", "sceneId"),
            )
        val duplicate = source.copy(
            id = "sc-${UUID.randomUUID().toString().take(8)}",
            name = "${source.name} (Copy)",
            sources = source.sources.map { it.copy(id = "src-${UUID.randomUUID().toString().take(6)}") },
        )
        _state.update { it.copy(scenes = it.scenes + duplicate) }
        return TgkResult.Success(duplicate)
    }

    fun renameScene(sceneId: String, newName: String): TgkResult<Unit> {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation("SCENE_NAME_BLANK", "Scene name must not be blank.", "newName"),
            )
        }
        if (_state.value.scenes.none { it.id == sceneId }) {
            return TgkResult.Failure(
                TgkError.Validation("SCENE_NOT_FOUND", "Scene '$sceneId' not found.", "sceneId"),
            )
        }
        _state.update { current ->
            current.copy(
                scenes = current.scenes.map { if (it.id == sceneId) it.copy(name = trimmed) else it },
            )
        }
        return TgkResult.Success(Unit)
    }

    fun addSource(sceneId: String, label: String, kind: SceneSourceKind): TgkResult<SceneSourceItem> {
        if (_state.value.scenes.none { it.id == sceneId }) {
            return TgkResult.Failure(
                TgkError.Validation("SCENE_NOT_FOUND", "Scene '$sceneId' not found.", "sceneId"),
            )
        }
        val item = SceneSourceItem(
            id = "src-${UUID.randomUUID().toString().take(6)}",
            label = label.trim().ifBlank { kind.name },
            kind = kind,
        )
        _state.update { current ->
            current.copy(
                scenes = current.scenes.map {
                    if (it.id == sceneId) it.copy(sources = it.sources + item) else it
                },
            )
        }
        return TgkResult.Success(item)
    }

    fun removeSource(sceneId: String, sourceId: String) {
        _state.update { current ->
            current.copy(
                scenes = current.scenes.map { scene ->
                    if (scene.id == sceneId) {
                        scene.copy(sources = scene.sources.filterNot { it.id == sourceId })
                    } else {
                        scene
                    }
                },
            )
        }
    }

    fun switchActiveScene(sceneId: String): TgkResult<StudioSceneModel> {
        val target = _state.value.scenes.firstOrNull { it.id == sceneId }
            ?: return TgkResult.Failure(
                TgkError.Validation("SCENE_NOT_FOUND", "Scene '$sceneId' not found.", "sceneId"),
            )
        _state.update { it.copy(activeSceneId = target.id) }
        return TgkResult.Success(target)
    }

    fun saveSceneProfile(profileName: String): TgkResult<SavedSceneProfile> {
        val trimmed = profileName.trim()
        if (trimmed.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation("PROFILE_NAME_BLANK", "Profile name must not be blank.", "profileName"),
            )
        }
        val snapshot = _state.value
        val profile = SavedSceneProfile(
            profileId = "prof-${UUID.randomUUID().toString().take(8)}",
            profileName = trimmed,
            scenes = snapshot.scenes,
            activeSceneId = snapshot.activeSceneId,
            savedAtEpochMs = clockEpochMs(),
        )
        _state.update { it.copy(savedProfiles = listOf(profile) + it.savedProfiles) }
        return TgkResult.Success(profile)
    }

    fun loadSceneProfile(profileId: String): TgkResult<Unit> {
        val profile = _state.value.savedProfiles.firstOrNull { it.profileId == profileId }
            ?: return TgkResult.Failure(
                TgkError.Validation("PROFILE_NOT_FOUND", "Scene profile '$profileId' not found.", "profileId"),
            )
        _state.update {
            it.copy(
                scenes = profile.scenes,
                activeSceneId = profile.activeSceneId,
            )
        }
        return TgkResult.Success(Unit)
    }
}

enum class OverlayMediaType {
    TEXT,
    LOGO,
    IMAGE_PNG,
    ANIMATED_GIF,

    /** HTML page or URL rendered by an offscreen WebView and drawn as an image layer (see [OverlayLayerModel.webSource]). */
    WEB,

    /** The live camera (facecam). Position and size are edited like any other layer. */
    FACECAM,

    /** Viewer chat drawn on the video. [OverlayLayerModel.textContent] holds lines of `author<TAB>message`. */
    CHAT,

    /** The captured game screen itself. Its box says where the game sits in the 16:9 and in the 9:16 output. */
    SCREEN,
}

/** Id of the always-present game screen layer. */
const val SCREEN_LAYER_ID = "ov-screen"

enum class OverlayTransitionType {
    NONE,
    FADE,
    SLIDE_LEFT,
    SLIDE_UP,
    SCALE_POP,
}

data class OverlayLayerModel(
    val id: String,
    val title: String,
    val mediaType: OverlayMediaType,
    val textContent: String = "",
    val subtext: String = "",
    val assetUri: String? = null,
    val positionXPercent: Float = 8f,
    val positionYPercent: Float = 8f,
    val opacity: Float = 1f,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val transition: OverlayTransitionType = OverlayTransitionType.FADE,
    val visible: Boolean = true,
    /** Size of the layer box as % of the frame (images use their own aspect ratio). */
    val widthPercent: Float = 28f,
    val heightPercent: Float = 16f,
    /** For [OverlayMediaType.WEB]: an http(s) URL, or raw HTML. */
    val webSource: String = "",
    /** Locked layers cannot be selected or moved in the scene editor. */
    val locked: Boolean = false,
    /** Ready-made look for a [OverlayMediaType.TEXT] layer (LIVE badge, Playing badge, lower third, ticker...). Null = plain text box. */
    val textStyle: com.tgk.studio.domain.creator.AnimatedTextStyle? = null,
)

/** The two output canvases. Each has its own overlay layout, because a 16:9 and a 9:16 frame need different placement. */
enum class OverlayCanvas { LANDSCAPE, PORTRAIT }

/** Both overlay layouts, as drawn into the matching outputs. */
data class OverlayLayouts(
    val landscape: List<OverlayLayerModel>,
    val portrait: List<OverlayLayerModel>,
)

/**
 * Shared application service managing GPU-composited broadcast overlay layers:
 * PNG, GIF, Text, Logo positioning, transitions, z-order, opacity, scale, and rotation.
 *
 * There are two layouts: [OverlayCanvas.LANDSCAPE] (16:9 outputs) and [OverlayCanvas.PORTRAIT] (9:16 outputs).
 * [layers] and every editing method act on the canvas chosen with [setEditingCanvas]; [layouts] always holds both.
 */
class StudioOverlayService {
    private val lock = Any()
    private var landscape: List<OverlayLayerModel> = defaultLandscape()
    private var portrait: List<OverlayLayerModel> = defaultPortrait()
    private val _editing = MutableStateFlow(OverlayCanvas.LANDSCAPE)
    private val _layers = MutableStateFlow(landscape)
    private val _layouts = MutableStateFlow(OverlayLayouts(landscape, portrait))

    val editingCanvas: StateFlow<OverlayCanvas> = _editing.asStateFlow()

    /** Layers of the canvas currently being edited. */
    val layers: StateFlow<List<OverlayLayerModel>> = _layers.asStateFlow()

    /** Both layouts (what the outputs draw). */
    val layouts: StateFlow<OverlayLayouts> = _layouts.asStateFlow()

    // ---- Undo / redo (both canvases are snapshotted together) ----
    private val undoStack = ArrayDeque<OverlayLayouts>()
    private val redoStack = ArrayDeque<OverlayLayouts>()
    private var lastCoalesceKey: String? = null
    private var lastCoalesceAtMs = 0L
    private val _canUndo = MutableStateFlow(false)
    private val _canRedo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    /**
     * Saves the current layouts so the next change can be undone. Changes with the same [coalesceKey] within
     * 800 ms (one drag / slider gesture produces dozens) share a single undo step.
     * Must be called inside `synchronized(lock)`.
     */
    private fun recordUndo(coalesceKey: String? = null) {
        val now = System.currentTimeMillis()
        if (coalesceKey != null && coalesceKey == lastCoalesceKey && now - lastCoalesceAtMs < 800L) {
            lastCoalesceAtMs = now
            return
        }
        lastCoalesceKey = coalesceKey
        lastCoalesceAtMs = now
        undoStack.addLast(OverlayLayouts(landscape, portrait))
        while (undoStack.size > 50) undoStack.removeFirst()
        redoStack.clear()
        _canUndo.value = true
        _canRedo.value = false
    }

    private fun restore(layouts: OverlayLayouts) {
        landscape = layouts.landscape
        portrait = layouts.portrait
        _layers.value = if (_editing.value == OverlayCanvas.LANDSCAPE) landscape else portrait
        _layouts.value = OverlayLayouts(landscape, portrait)
        lastCoalesceKey = null
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    fun undo(): Boolean = synchronized(lock) {
        val previous = undoStack.removeLastOrNull() ?: return@synchronized false
        redoStack.addLast(OverlayLayouts(landscape, portrait))
        restore(previous)
        true
    }

    fun redo(): Boolean = synchronized(lock) {
        val next = redoStack.removeLastOrNull() ?: return@synchronized false
        undoStack.addLast(OverlayLayouts(landscape, portrait))
        restore(next)
        true
    }

    /** Adds or replaces a layer on each canvas (used for the facecam, which should exist in both layouts). */
    fun upsertOnBothCanvases(landscapeLayer: OverlayLayerModel, portraitLayer: OverlayLayerModel) = synchronized(lock) {
        recordUndo()
        fun upsert(list: List<OverlayLayerModel>, layer: OverlayLayerModel) =
            if (list.any { it.id == layer.id }) list.map { if (it.id == layer.id) layer else it } else list + layer
        landscape = upsert(landscape, landscapeLayer)
        portrait = upsert(portrait, portraitLayer)
        _layers.value = if (_editing.value == OverlayCanvas.LANDSCAPE) landscape else portrait
        _layouts.value = OverlayLayouts(landscape, portrait)
    }

    /** Applies [transform] to the layer with [id] on both canvases (keeps each canvas's own placement). */
    fun updateOnBothCanvases(id: String, transform: (OverlayLayerModel) -> OverlayLayerModel) = synchronized(lock) {
        recordUndo("both:$id")
        landscape = landscape.map { if (it.id == id) transform(it) else it }
        portrait = portrait.map { if (it.id == id) transform(it) else it }
        _layers.value = if (_editing.value == OverlayCanvas.LANDSCAPE) landscape else portrait
        _layouts.value = OverlayLayouts(landscape, portrait)
    }

    /** Changes the game screen layer of each canvas separately (their frames have different aspect ratios). */
    fun updateScreenLayers(
        landscapeChange: (OverlayLayerModel) -> OverlayLayerModel,
        portraitChange: (OverlayLayerModel) -> OverlayLayerModel,
    ) = synchronized(lock) {
        recordUndo("screen")
        landscape = landscape.map { if (it.id == SCREEN_LAYER_ID) landscapeChange(it) else it }
        portrait = portrait.map { if (it.id == SCREEN_LAYER_ID) portraitChange(it) else it }
        _layers.value = if (_editing.value == OverlayCanvas.LANDSCAPE) landscape else portrait
        _layouts.value = OverlayLayouts(landscape, portrait)
    }

    /**
     * Loads saved layouts (app start). Not an edit: undo/redo history is cleared and nothing is recorded.
     * A layout without the game screen layer gets the default one back, so the game picture can never disappear.
     */
    fun restore(savedLandscape: List<OverlayLayerModel>, savedPortrait: List<OverlayLayerModel>) = synchronized(lock) {
        fun withScreen(saved: List<OverlayLayerModel>, defaults: List<OverlayLayerModel>): List<OverlayLayerModel> =
            if (saved.isEmpty()) defaults
            else if (saved.any { it.id == SCREEN_LAYER_ID }) saved
            else defaults.filter { it.id == SCREEN_LAYER_ID } + saved
        landscape = withScreen(savedLandscape, defaultLandscape())
        portrait = withScreen(savedPortrait, defaultPortrait())
        undoStack.clear()
        redoStack.clear()
        _canUndo.value = false
        _canRedo.value = false
        _layers.value = if (_editing.value == OverlayCanvas.LANDSCAPE) landscape else portrait
        _layouts.value = OverlayLayouts(landscape, portrait)
    }

    fun setEditingCanvas(canvas: OverlayCanvas) = synchronized(lock) {
        if (_editing.value == canvas) return@synchronized
        _editing.value = canvas
        _layers.value = if (canvas == OverlayCanvas.LANDSCAPE) landscape else portrait
    }

    private fun mutate(coalesceKey: String? = null, change: (List<OverlayLayerModel>) -> List<OverlayLayerModel>) = synchronized(lock) {
        recordUndo(coalesceKey)
        val updated = change(_layers.value)
        if (_editing.value == OverlayCanvas.LANDSCAPE) landscape = updated else portrait = updated
        _layers.value = updated
        _layouts.value = OverlayLayouts(landscape, portrait)
    }

    fun addLayer(layer: OverlayLayerModel) {
        mutate { it + layer }
    }

    fun removeLayer(id: String) {
        if (id == SCREEN_LAYER_ID) return
        mutate { list -> list.filterNot { it.id == id } }
    }

    fun updateLayer(id: String, transform: (OverlayLayerModel) -> OverlayLayerModel) {
        mutate("upd:${_editing.value}:$id") { list ->
            list.map { existing ->
                if (existing.id == id) {
                    val updated = transform(existing)
                    // The game screen may be dragged past the frame edge (crop / fill); other layers stay inside.
                    val isScreen = updated.mediaType == OverlayMediaType.SCREEN
                    val minPos = if (isScreen) -400f else 0f
                    val maxPos = if (isScreen) 400f else 100f
                    updated.copy(
                        positionXPercent = updated.positionXPercent.coerceIn(minPos, maxPos),
                        positionYPercent = updated.positionYPercent.coerceIn(minPos, maxPos),
                        opacity = updated.opacity.coerceIn(0f, 1f),
                        scale = updated.scale.coerceIn(0.25f, 2.5f),
                        rotationDegrees = updated.rotationDegrees.coerceIn(-180f, 180f),
                    )
                } else {
                    existing
                }
            }
        }
    }

    fun moveLayerOrder(id: String, delta: Int) {
        mutate { list ->
            val index = list.indexOfFirst { it.id == id }
            if (index == -1) return@mutate list
            // Any layer, the game screen included, can go in front of or behind any other.
            val targetIndex = (index + delta).coerceIn(0, list.lastIndex)
            if (targetIndex == index) return@mutate list
            val mutable = list.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(targetIndex, item)
            mutable
        }
    }

    /**
     * Replaces the *other* canvas with a copy of the one being edited, converting sizes so a layer keeps the
     * same pixel size (a 16:9 and a 9:16 frame have different percent-to-pixel ratios) and the same centre.
     * Copies get new ids so the two layouts never share textures.
     */
    fun copyEditingLayoutToOtherCanvas(newId: () -> String) = synchronized(lock) {
        recordUndo()
        val toPortrait = _editing.value == OverlayCanvas.LANDSCAPE
        val source = _layers.value
        // Pixel ratio between the frames, taking the master as 1920x1080 / 1080x1920.
        val wFactor = if (toPortrait) 1920f / 1080f else 1080f / 1920f
        val hFactor = 1f / wFactor
        val destScreen = (if (toPortrait) portrait else landscape).firstOrNull { it.id == SCREEN_LAYER_ID }
        val screenIndexInSource = source.indexOfFirst { it.id == SCREEN_LAYER_ID }.coerceAtLeast(0)
        val others = source.filter { it.id != SCREEN_LAYER_ID }.map { l ->
            var w = l.widthPercent * wFactor
            var h = l.heightPercent * hFactor
            val fit = minOf(1f, 100f / (w * l.scale).coerceAtLeast(0.01f))
            w *= fit
            h *= fit
            val cx = l.positionXPercent + l.widthPercent * l.scale / 2f
            val cy = l.positionYPercent + l.heightPercent * l.scale / 2f
            l.copy(
                id = if (l.id == "ov-logo") l.id else newId(),
                widthPercent = w,
                heightPercent = h,
                positionXPercent = (cx - w * l.scale / 2f).coerceIn(0f, 100f),
                positionYPercent = (cy - h * l.scale / 2f).coerceIn(0f, 100f),
            )
        }
        // The game screen keeps the same place in the stack as in the layout being copied.
        val converted = others.toMutableList().also { list ->
            if (destScreen != null) list.add(screenIndexInSource.coerceAtMost(list.size), destScreen)
        }
        if (toPortrait) portrait = converted else landscape = converted
        _layouts.value = OverlayLayouts(landscape, portrait)
    }

    private companion object {
        fun screenLayer(portrait: Boolean) = OverlayLayerModel(
            id = SCREEN_LAYER_ID,
            title = "Screen capture",
            mediaType = OverlayMediaType.SCREEN,
            // 16:9 game: fills the 16:9 frame; in 9:16 the whole game sits as a band across the middle.
            widthPercent = 100f,
            heightPercent = if (portrait) 31.64f else 100f,
            positionXPercent = 0f,
            positionYPercent = if (portrait) 34.18f else 0f,
            // Unlocked so the game box can be dragged right away (Prism lets you lock it with the padlock on the box).
            locked = false,
        )

        fun defaultLandscape() = listOf(
            screenLayer(portrait = false),
            OverlayLayerModel(
                id = "ov-logo",
                title = "TGK Brand Logo",
                mediaType = OverlayMediaType.LOGO,
                textContent = "TGK STUDIO",
                subtext = "LIVE PRODUCTION",
                widthPercent = 8f,
                heightPercent = 14.2f,
                positionXPercent = 4f,
                positionYPercent = 5f,
                transition = OverlayTransitionType.FADE,
            ),
            OverlayLayerModel(
                id = "ov-lower-third",
                title = "Host Lower Third",
                mediaType = OverlayMediaType.TEXT,
                textContent = "TGK STUDIO Broadcast Desk",
                subtext = "16:9 + 9:16 Multi-Output",
                positionXPercent = 4f,
                positionYPercent = 80f,
                transition = OverlayTransitionType.SLIDE_UP,
            ),
        )

        /** Same pixel sizes as the landscape defaults, placed for a tall frame. */
        fun defaultPortrait() = listOf(
            screenLayer(portrait = true),
            OverlayLayerModel(
                id = "ov-logo",
                title = "TGK Brand Logo",
                mediaType = OverlayMediaType.LOGO,
                textContent = "TGK STUDIO",
                subtext = "LIVE PRODUCTION",
                widthPercent = 14.2f,
                heightPercent = 8f,
                positionXPercent = 6f,
                positionYPercent = 4f,
                transition = OverlayTransitionType.FADE,
            ),
            OverlayLayerModel(
                id = "p-lower-third",
                title = "Host Lower Third",
                mediaType = OverlayMediaType.TEXT,
                textContent = "TGK STUDIO Broadcast Desk",
                subtext = "16:9 + 9:16 Multi-Output",
                widthPercent = 80f,
                heightPercent = 9f,
                positionXPercent = 10f,
                positionYPercent = 84f,
                transition = OverlayTransitionType.SLIDE_UP,
            ),
        )
    }
}
