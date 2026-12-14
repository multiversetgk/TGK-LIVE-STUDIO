package com.tgk.studio.domain.creator

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.model.OrientationProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class CreatorMediaSourceType {
    /** Viewer chat; content = lines of `author<TAB>message`. */
    CHAT,
    PNG,
    JPEG,
    GIF,
    LOCAL_VIDEO,
    TEXT,
    QR_CODE,
    LOGO,
    AUDIO_ASSET,
    VIDEO_PLAYLIST,
    IMAGE_PLAYLIST,
    WEB_WIDGET,
    EXTERNAL_RTMP,

    /** Live camera (facecam) drawn from the compositor's second video source. */
    CAMERA,

    /** The master capture (game screen / camera) itself; its box decides where the game sits in each output. */
    SCREEN,
}

@Serializable
enum class AnimatedTextStyle {
    STREAM_TITLE,
    CHANNEL_BRANDING,
    SOCIAL_USERNAME,
    SCROLLING_TICKER,
    LIVE_ANNOUNCEMENT,
    LOWER_THIRD,
}

@Serializable
enum class EntranceAnimation {
    NONE,
    FADE_IN,
    SLIDE_LEFT,
    SLIDE_UP,
    ZOOM_POP,
    TYPEWRITER,
}

@Serializable
enum class ExitAnimation {
    NONE,
    FADE_OUT,
    SLIDE_RIGHT,
    SLIDE_DOWN,
    ZOOM_OUT,
}

@Serializable
enum class LoopAnimation {
    NONE,
    SCROLL_MARQUEE,
    PULSE_GLOW,
}

@Serializable
enum class SceneTransitionType {
    CUT,
    CROSSFADE,
    SLIDE_LEFT,
    WIPE_RIGHT,
    STINGER_FLASH,
}

@Serializable
enum class CreatorStudioPresetId {
    GAMING,
    JUST_CHATTING,
    RETRO_GAMING,
    TOURNAMENT,
    STARTING_SOON,
    BRB,
    ENDING,
}

@Serializable
data class AssetLicenseRecord(
    val licenseId: String,
    val attribution: String,
    val origin: String,
    val commercialStreamingPermitted: Boolean = true,
)

object LicensedAssetCatalog {
    val TGK_ORIGINAL_VECTOR = AssetLicenseRecord(
        licenseId = "TGK-Original-Vector-1.0",
        attribution = "TGK STUDIO Original Procedural Graphics",
        origin = "bundled://tgk-vectors",
        commercialStreamingPermitted = true,
    )
    val CC0_AUDIO_STINGER = AssetLicenseRecord(
        licenseId = "CC0-1.0",
        attribution = "Public Domain Studio Synth Stingers",
        origin = "bundled://tgk-cc0-audio",
        commercialStreamingPermitted = true,
    )
    val USER_SUPPLIED_MEDIA = AssetLicenseRecord(
        licenseId = "USER-OWNED",
        attribution = "Creator Local Device Media",
        origin = "content://media/external",
        commercialStreamingPermitted = true,
    )
}

@Serializable
data class CreatorOverlayLayer(
    val id: String,
    val title: String,
    val sourceType: CreatorMediaSourceType,
    val textStyle: AnimatedTextStyle? = null,
    val content: String = "",
    val subtext: String = "",
    val assetUri: String? = null,
    val playlistUris: List<String> = emptyList(),
    val playlistIntervalSeconds: Int = 8,
    val qrPayload: String? = null,
    val xPercent: Float = 6f,
    val yPercent: Float = 8f,
    val widthPercent: Float = 28f,
    val heightPercent: Float = 16f,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val opacity: Float = 1f,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val zIndex: Int = 0,
    val entranceAnimation: EntranceAnimation = EntranceAnimation.FADE_IN,
    val exitAnimation: ExitAnimation = ExitAnimation.FADE_OUT,
    val loopAnimation: LoopAnimation = LoopAnimation.NONE,
    val license: AssetLicenseRecord = LicensedAssetCatalog.TGK_ORIGINAL_VECTOR,
    val estimatedWidthPx: Int = 512,
    val estimatedHeightPx: Int = 512,
    val gifFrameCount: Int = 1,
    val gifFps: Int = 15,
)

@Serializable
data class CreatorSourceGroup(
    val id: String,
    val name: String,
    val layerIds: List<String>,
    val visible: Boolean = true,
    val locked: Boolean = false,
)

@Serializable
data class CreatorScene(
    val id: String,
    val name: String,
    val orientation: OrientationProfile,
    val transition: SceneTransitionType = SceneTransitionType.CROSSFADE,
    val transitionDurationMs: Int = 350,
    val layerIds: List<String> = emptyList(),
    val groups: List<CreatorSourceGroup> = emptyList(),
    val presetOrigin: CreatorStudioPresetId? = null,
)

@Serializable
data class CreatorStudioSnapshot(
    val schemaVersion: Int = 1,
    val savedAtEpochMs: Long,
    val activeLandscapeSceneId: String,
    val activePortraitSceneId: String,
    val scenes: List<CreatorScene>,
    val layers: List<CreatorOverlayLayer>,
)

@Serializable
data class LocalMediaPermissionState(
    val androidApiLevel: Int = 34,
    val readMediaImages: Boolean = false,
    val readMediaVideo: Boolean = false,
    val readMediaAudio: Boolean = false,
    val readMediaVisualUserSelected: Boolean = false,
    val legacyReadExternalStorage: Boolean = false,
) {
    fun hasImageAccess(): Boolean =
        if (androidApiLevel >= 33) readMediaImages || readMediaVisualUserSelected else legacyReadExternalStorage

    fun hasVideoAccess(): Boolean =
        if (androidApiLevel >= 33) readMediaVideo || readMediaVisualUserSelected else legacyReadExternalStorage

    fun hasAudioAccess(): Boolean =
        if (androidApiLevel >= 33) readMediaAudio else legacyReadExternalStorage
}

@Serializable
enum class CompatibilityStatus {
    COMPATIBLE,
    PERMISSION_REQUIRED,
    DEGRADED_OPTIMIZED,
    UNSUPPORTED,
}

data class SourceCompatibilityReport(
    val layerId: String,
    val sourceType: CreatorMediaSourceType,
    val status: CompatibilityStatus,
    val requiredPermission: String? = null,
    val detail: String,
)

object SourceCompatibilityManager {
    private val DEFAULT_WIDGET_HOST_SUFFIXES = setOf(
        "streamelements.com",
        "streamlabs.com",
        "obs.ninja",
        "vdo.ninja",
        "tgkstudio.app",
    )

    fun evaluate(
        layer: CreatorOverlayLayer,
        permissions: LocalMediaPermissionState,
        allowedWidgetHostSuffixes: Set<String> = DEFAULT_WIDGET_HOST_SUFFIXES,
    ): SourceCompatibilityReport {
        if (!layer.license.commercialStreamingPermitted) {
            return SourceCompatibilityReport(
                layerId = layer.id,
                sourceType = layer.sourceType,
                status = CompatibilityStatus.UNSUPPORTED,
                detail = "Blocked: Asset license '${layer.license.licenseId}' does not permit commercial broadcast.",
            )
        }

        return when (layer.sourceType) {
            CreatorMediaSourceType.PNG,
            CreatorMediaSourceType.JPEG,
            CreatorMediaSourceType.GIF,
            CreatorMediaSourceType.IMAGE_PLAYLIST -> {
                val requiresLocalPerm = layer.assetUri?.startsWith("content://") == true ||
                    layer.playlistUris.any { it.startsWith("content://") }
                if (requiresLocalPerm && !permissions.hasImageAccess()) {
                    val perm = if (permissions.androidApiLevel >= 33) {
                        "android.permission.READ_MEDIA_IMAGES"
                    } else {
                        "android.permission.READ_EXTERNAL_STORAGE"
                    }
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.PERMISSION_REQUIRED,
                        requiredPermission = perm,
                        detail = "Grant $perm (or Android 14+ Photo Picker access) to read local images/GIFs.",
                    )
                } else if (layer.sourceType == CreatorMediaSourceType.GIF && layer.gifFrameCount > 60) {
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.DEGRADED_OPTIMIZED,
                        detail = "Animated GIF (${layer.gifFrameCount} frames) will stream via LRU GPU texture cache capped at 15 fps.",
                    )
                } else {
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.COMPATIBLE,
                        detail = "Ready for OpenGL ES 2.0 2D texture upload.",
                    )
                }
            }

            CreatorMediaSourceType.LOCAL_VIDEO,
            CreatorMediaSourceType.VIDEO_PLAYLIST -> {
                val requiresLocalPerm = layer.assetUri?.startsWith("content://") == true ||
                    layer.playlistUris.any { it.startsWith("content://") }
                if (requiresLocalPerm && !permissions.hasVideoAccess()) {
                    val perm = if (permissions.androidApiLevel >= 33) {
                        "android.permission.READ_MEDIA_VIDEO"
                    } else {
                        "android.permission.READ_EXTERNAL_STORAGE"
                    }
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.PERMISSION_REQUIRED,
                        requiredPermission = perm,
                        detail = "Grant $perm to decode local video files via hardware SurfaceTexture.",
                    )
                } else {
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.COMPATIBLE,
                        detail = "Hardware MediaCodec -> OES SurfaceTexture zero-copy decoding active.",
                    )
                }
            }

            CreatorMediaSourceType.AUDIO_ASSET -> {
                val requiresLocalPerm = layer.assetUri?.startsWith("content://") == true
                if (requiresLocalPerm && !permissions.hasAudioAccess()) {
                    val perm = if (permissions.androidApiLevel >= 33) {
                        "android.permission.READ_MEDIA_AUDIO"
                    } else {
                        "android.permission.READ_EXTERNAL_STORAGE"
                    }
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.PERMISSION_REQUIRED,
                        requiredPermission = perm,
                        detail = "Grant $perm to load local audio stingers/BGM into AudioMixerEngine.",
                    )
                } else {
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.COMPATIBLE,
                        detail = "Routes cleanly into 48 kHz PCM AudioMixerEngine asset bus.",
                    )
                }
            }

            CreatorMediaSourceType.WEB_WIDGET -> {
                val uri = layer.assetUri?.trim().orEmpty()
                if (!uri.startsWith("https://")) {
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.UNSUPPORTED,
                        detail = "Web widgets must use encrypted https:// URLs on an allowlisted widget host.",
                    )
                } else {
                    val host = uri.removePrefix("https://").substringBefore("/").substringBefore(":").lowercase()
                    val allowed = allowedWidgetHostSuffixes.any { suffix ->
                        host == suffix || host.endsWith(".$suffix")
                    }
                    if (!allowed) {
                        SourceCompatibilityReport(
                            layerId = layer.id,
                            sourceType = layer.sourceType,
                            status = CompatibilityStatus.UNSUPPORTED,
                            detail = "Host '$host' is not in the supported offscreen widget allowlist.",
                        )
                    } else {
                        SourceCompatibilityReport(
                            layerId = layer.id,
                            sourceType = layer.sourceType,
                            status = CompatibilityStatus.DEGRADED_OPTIMIZED,
                            detail = "Supported HTTPS widget host ($host) rendered via isolated offscreen surface at 30 fps.",
                        )
                    }
                }
            }

            CreatorMediaSourceType.EXTERNAL_RTMP -> {
                val uri = layer.assetUri?.trim().orEmpty()
                val validScheme = uri.startsWith("rtmp://") || uri.startsWith("rtmps://")
                val isPrivateHost = uri.contains("127.0.0.1") ||
                    uri.contains("localhost") ||
                    uri.contains("169.254.")
                if (!validScheme || isPrivateHost) {
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.UNSUPPORTED,
                        detail = "External RTMP source requires a non-loopback rtmp:// or rtmps:// ingest URL.",
                    )
                } else {
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.COMPATIBLE,
                        detail = "External RTMP pull source decoded to hardware OES texture.",
                    )
                }
            }

            CreatorMediaSourceType.QR_CODE -> {
                if (layer.qrPayload.isNullOrBlank()) {
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.UNSUPPORTED,
                        detail = "QR Code overlay requires a non-empty URL or creator handle payload.",
                    )
                } else {
                    SourceCompatibilityReport(
                        layerId = layer.id,
                        sourceType = layer.sourceType,
                        status = CompatibilityStatus.COMPATIBLE,
                        detail = "Procedural QR matrix rasterized directly to GPU RGBA texture.",
                    )
                }
            }

            CreatorMediaSourceType.SCREEN -> SourceCompatibilityReport(
                layerId = layer.id,
                sourceType = layer.sourceType,
                status = CompatibilityStatus.COMPATIBLE,
                detail = "Master capture placement (position/size per output).",
            )

            CreatorMediaSourceType.CAMERA -> SourceCompatibilityReport(
                layerId = layer.id,
                sourceType = layer.sourceType,
                status = CompatibilityStatus.COMPATIBLE,
                detail = "Live camera facecam rendered from a dedicated OES texture.",
            )

            CreatorMediaSourceType.TEXT,
            CreatorMediaSourceType.CHAT,
            CreatorMediaSourceType.LOGO -> SourceCompatibilityReport(
                layerId = layer.id,
                sourceType = layer.sourceType,
                status = CompatibilityStatus.COMPATIBLE,
                detail = "Hardware-accelerated Canvas-to-GLES20 texture layer.",
            )
        }
    }
}

data class LayerMemoryDirective(
    val layerId: String,
    val rawEstimatedMb: Double,
    val optimizedMb: Double,
    val downsampleScale: Float,
    val cappedFps: Int,
    val useZeroCopySurfaceTexture: Boolean,
    val lruCacheMaxFrames: Int,
    val note: String,
)

data class MediaMemoryBudgetPlan(
    val budgetMb: Int,
    val totalRawMb: Double,
    val totalOptimizedMb: Double,
    val withinBudget: Boolean,
    val directives: List<LayerMemoryDirective>,
    val warning: String? = null,
)

/**
 * Prevents Android Bitmap / GPU texture OOM by enforcing downsampling, LRU GIF frame ceilings,
 * FPS caps, and zero-copy SurfaceTexture decoding for local videos and playlists.
 */
object GifAndVideoMemoryOptimizer {
    private const val BYTES_PER_MB = 1024.0 * 1024.0
    private const val MAX_GIF_DIMENSION_PX = 512
    private const val MAX_GIF_LRU_FRAMES = 16
    private const val MAX_IMAGE_DIMENSION_PX = 1280

    fun evaluateMemoryPlan(
        layers: Collection<CreatorOverlayLayer>,
        budgetMb: Int = 64,
    ): MediaMemoryBudgetPlan {
        val directives = layers.filter { it.visible }.map { layer ->
            val w = layer.estimatedWidthPx.coerceAtLeast(64)
            val h = layer.estimatedHeightPx.coerceAtLeast(64)
            when (layer.sourceType) {
                CreatorMediaSourceType.GIF -> {
                    val frames = layer.gifFrameCount.coerceAtLeast(2)
                    val rawMb = (w.toDouble() * h.toDouble() * 4.0 * frames) / BYTES_PER_MB
                    val maxDim = maxOf(w, h)
                    val scale = if (maxDim > MAX_GIF_DIMENSION_PX) {
                        MAX_GIF_DIMENSION_PX.toFloat() / maxDim.toFloat()
                    } else {
                        1f
                    }
                    val cachedFrames = minOf(frames, MAX_GIF_LRU_FRAMES)
                    val cappedFps = minOf(layer.gifFps.coerceAtLeast(1), 15)
                    val optW = (w * scale).toInt().coerceAtLeast(64)
                    val optH = (h * scale).toInt().coerceAtLeast(64)
                    val optMb = (optW.toDouble() * optH.toDouble() * 4.0 * cachedFrames) / BYTES_PER_MB
                    LayerMemoryDirective(
                        layerId = layer.id,
                        rawEstimatedMb = rawMb,
                        optimizedMb = optMb,
                        downsampleScale = scale,
                        cappedFps = cappedFps,
                        useZeroCopySurfaceTexture = false,
                        lruCacheMaxFrames = cachedFrames,
                        note = "GIF ring buffer capped at $cachedFrames frames (${optW}x${optH} @ ${cappedFps}fps).",
                    )
                }

                CreatorMediaSourceType.LOCAL_VIDEO,
                CreatorMediaSourceType.VIDEO_PLAYLIST,
                CreatorMediaSourceType.EXTERNAL_RTMP -> {
                    val rawCpuMb = (w.toDouble() * h.toDouble() * 4.0 * 3.0) / BYTES_PER_MB
                    // Zero-copy SurfaceTexture keeps decode buffers in MediaCodec hardware gralloc pool (~4 MB overhead)
                    val surfaceMb = 4.0
                    LayerMemoryDirective(
                        layerId = layer.id,
                        rawEstimatedMb = rawCpuMb,
                        optimizedMb = surfaceMb,
                        downsampleScale = 1f,
                        cappedFps = 30,
                        useZeroCopySurfaceTexture = true,
                        lruCacheMaxFrames = 2,
                        note = "Hardware MediaCodec -> OES SurfaceTexture (zero CPU bitmap copy).",
                    )
                }

                CreatorMediaSourceType.PNG,
                CreatorMediaSourceType.JPEG,
                CreatorMediaSourceType.IMAGE_PLAYLIST -> {
                    val rawMb = (w.toDouble() * h.toDouble() * 4.0) / BYTES_PER_MB
                    val maxDim = maxOf(w, h)
                    val scale = if (maxDim > MAX_IMAGE_DIMENSION_PX) {
                        MAX_IMAGE_DIMENSION_PX.toFloat() / maxDim.toFloat()
                    } else {
                        1f
                    }
                    val optW = (w * scale).toInt().coerceAtLeast(64)
                    val optH = (h * scale).toInt().coerceAtLeast(64)
                    val optMb = (optW.toDouble() * optH.toDouble() * 4.0) / BYTES_PER_MB
                    LayerMemoryDirective(
                        layerId = layer.id,
                        rawEstimatedMb = rawMb,
                        optimizedMb = optMb,
                        downsampleScale = scale,
                        cappedFps = 1,
                        useZeroCopySurfaceTexture = false,
                        lruCacheMaxFrames = 1,
                        note = if (scale < 1f) "Downsampled to ${optW}x${optH} GPU texture." else "Native GPU texture.",
                    )
                }

                else -> {
                    val mb = 1.0
                    LayerMemoryDirective(
                        layerId = layer.id,
                        rawEstimatedMb = mb,
                        optimizedMb = mb,
                        downsampleScale = 1f,
                        cappedFps = 30,
                        useZeroCopySurfaceTexture = false,
                        lruCacheMaxFrames = 1,
                        note = "Lightweight procedural texture.",
                    )
                }
            }
        }

        val totalRaw = directives.sumOf { it.rawEstimatedMb }
        val totalOpt = directives.sumOf { it.optimizedMb }
        val withinBudget = totalOpt <= budgetMb.toDouble()
        val warning = if (!withinBudget) {
            "Active overlay GPU memory (${"%.1f".format(totalOpt)} MB) exceeds ${budgetMb} MB ceiling. Hide unused GIF/video layers."
        } else {
            null
        }
        return MediaMemoryBudgetPlan(
            budgetMb = budgetMb,
            totalRawMb = totalRaw,
            totalOptimizedMb = totalOpt,
            withinBudget = withinBudget,
            directives = directives,
            warning = warning,
        )
    }
}

data class CreatorStudioState(
    val activeLandscapeSceneId: String,
    val activePortraitSceneId: String,
    val scenes: List<CreatorScene>,
    val layers: List<CreatorOverlayLayer>,
    val activePreset: CreatorStudioPresetId? = null,
    val permissions: LocalMediaPermissionState = LocalMediaPermissionState(),
    val memoryPlan: MediaMemoryBudgetPlan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(emptyList()),
)

/**
 * Pure domain Creator Studio engine powering editable scenes, multi-layer overlays,
 * animated text, 7 broadcast presets, source grouping, transitions, compatibility checks,
 * memory optimization, and JSON save/restore.
 */
class CreatorStudioManager(
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow(buildInitialState())
    val state: StateFlow<CreatorStudioState> = _state.asStateFlow()

    fun addLayer(layer: CreatorOverlayLayer): TgkResult<CreatorOverlayLayer> {
        val clamped = clampLayer(layer)
        _state.update { current ->
            val nextLayers = current.layers + clamped
            current.copy(
                layers = nextLayers,
                memoryPlan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(nextLayers),
            )
        }
        return TgkResult.Success(clamped)
    }

    fun setLayerLocked(layerId: String, locked: Boolean): TgkResult<Unit> {
        if (_state.value.layers.none { it.id == layerId }) {
            return TgkResult.Failure(TgkError.Validation("LAYER_NOT_FOUND", "Overlay layer '$layerId' not found.", "layerId"))
        }
        _state.update { current ->
            current.copy(layers = current.layers.map { if (it.id == layerId) it.copy(locked = locked) else it })
        }
        return TgkResult.Success(Unit)
    }

    fun updateLayer(
        layerId: String,
        transform: (CreatorOverlayLayer) -> CreatorOverlayLayer,
    ): TgkResult<CreatorOverlayLayer> {
        val existing = _state.value.layers.firstOrNull { it.id == layerId }
            ?: return TgkResult.Failure(TgkError.Validation("LAYER_NOT_FOUND", "Overlay layer '$layerId' not found.", "layerId"))
        if (existing.locked) {
            return TgkResult.Failure(
                TgkError.Validation("LAYER_LOCKED", "Unlock '${existing.title}' before editing its properties.", "locked"),
            )
        }
        val updated = clampLayer(transform(existing))
        _state.update { current ->
            val nextLayers = current.layers.map { if (it.id == layerId) updated else it }
            current.copy(
                layers = nextLayers,
                memoryPlan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(nextLayers),
            )
        }
        return TgkResult.Success(updated)
    }

    fun removeLayer(layerId: String): TgkResult<Unit> {
        val existing = _state.value.layers.firstOrNull { it.id == layerId }
            ?: return TgkResult.Failure(TgkError.Validation("LAYER_NOT_FOUND", "Overlay layer '$layerId' not found.", "layerId"))
        if (existing.locked) {
            return TgkResult.Failure(
                TgkError.Validation("LAYER_LOCKED", "Unlock '${existing.title}' before removing it.", "locked"),
            )
        }
        _state.update { current ->
            val nextLayers = current.layers.filterNot { it.id == layerId }
            current.copy(
                layers = nextLayers,
                memoryPlan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(nextLayers),
            )
        }
        return TgkResult.Success(Unit)
    }

    fun reorderLayer(layerId: String, delta: Int): TgkResult<Unit> {
        val currentLayers = _state.value.layers.sortedBy { it.zIndex }.toMutableList()
        val index = currentLayers.indexOfFirst { it.id == layerId }
        if (index == -1) {
            return TgkResult.Failure(TgkError.Validation("LAYER_NOT_FOUND", "Overlay layer '$layerId' not found.", "layerId"))
        }
        if (currentLayers[index].locked) {
            return TgkResult.Failure(TgkError.Validation("LAYER_LOCKED", "Unlock layer before reordering.", "locked"))
        }
        val target = (index + delta).coerceIn(0, currentLayers.lastIndex)
        if (target != index) {
            val item = currentLayers.removeAt(index)
            currentLayers.add(target, item)
            val reindexed = currentLayers.mapIndexed { idx, l -> l.copy(zIndex = idx) }
            _state.update { it.copy(layers = reindexed) }
        }
        return TgkResult.Success(Unit)
    }

    fun createScene(name: String, orientation: OrientationProfile, transition: SceneTransitionType = SceneTransitionType.CROSSFADE): TgkResult<CreatorScene> {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            return TgkResult.Failure(TgkError.Validation("SCENE_NAME_BLANK", "Scene name must not be blank.", "name"))
        }
        val scene = CreatorScene(
            id = "csc-${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            orientation = orientation,
            transition = transition,
        )
        _state.update { it.copy(scenes = it.scenes + scene) }
        return TgkResult.Success(scene)
    }

    fun duplicateScene(sceneId: String): TgkResult<CreatorScene> {
        val src = _state.value.scenes.firstOrNull { it.id == sceneId }
            ?: return TgkResult.Failure(TgkError.Validation("SCENE_NOT_FOUND", "Scene '$sceneId' not found.", "sceneId"))
        val copy = src.copy(
            id = "csc-${UUID.randomUUID().toString().take(8)}",
            name = "${src.name} (Copy)",
            groups = src.groups.map { it.copy(id = "grp-${UUID.randomUUID().toString().take(6)}") },
        )
        _state.update { it.copy(scenes = it.scenes + copy) }
        return TgkResult.Success(copy)
    }

    fun renameScene(sceneId: String, newName: String): TgkResult<Unit> {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) {
            return TgkResult.Failure(TgkError.Validation("SCENE_NAME_BLANK", "Scene name must not be blank.", "newName"))
        }
        if (_state.value.scenes.none { it.id == sceneId }) {
            return TgkResult.Failure(TgkError.Validation("SCENE_NOT_FOUND", "Scene '$sceneId' not found.", "sceneId"))
        }
        _state.update { c -> c.copy(scenes = c.scenes.map { if (it.id == sceneId) it.copy(name = trimmed) else it }) }
        return TgkResult.Success(Unit)
    }

    fun switchScene(sceneId: String): TgkResult<CreatorScene> {
        val target = _state.value.scenes.firstOrNull { it.id == sceneId }
            ?: return TgkResult.Failure(TgkError.Validation("SCENE_NOT_FOUND", "Scene '$sceneId' not found.", "sceneId"))
        _state.update { current ->
            when (target.orientation) {
                OrientationProfile.LANDSCAPE_16_9 -> current.copy(activeLandscapeSceneId = target.id)
                OrientationProfile.PORTRAIT_9_16 -> current.copy(activePortraitSceneId = target.id)
            }
        }
        return TgkResult.Success(target)
    }

    fun groupLayersInScene(
        sceneId: String,
        groupName: String,
        layerIds: List<String>,
    ): TgkResult<CreatorSourceGroup> {
        if (groupName.isBlank() || layerIds.isEmpty()) {
            return TgkResult.Failure(TgkError.Validation("INVALID_GROUP", "Provide a group name and at least one layer.", "group"))
        }
        if (_state.value.scenes.none { it.id == sceneId }) {
            return TgkResult.Failure(TgkError.Validation("SCENE_NOT_FOUND", "Scene '$sceneId' not found.", "sceneId"))
        }
        val group = CreatorSourceGroup(
            id = "grp-${UUID.randomUUID().toString().take(6)}",
            name = groupName.trim(),
            layerIds = layerIds.distinct(),
        )
        _state.update { current ->
            current.copy(
                scenes = current.scenes.map { sc ->
                    if (sc.id == sceneId) sc.copy(groups = sc.groups + group) else sc
                },
            )
        }
        return TgkResult.Success(group)
    }

    fun toggleGroupVisibility(sceneId: String, groupId: String): TgkResult<Unit> {
        val scene = _state.value.scenes.firstOrNull { it.id == sceneId }
            ?: return TgkResult.Failure(TgkError.Validation("SCENE_NOT_FOUND", "Scene '$sceneId' not found.", "sceneId"))
        val group = scene.groups.firstOrNull { it.id == groupId }
            ?: return TgkResult.Failure(TgkError.Validation("GROUP_NOT_FOUND", "Group '$groupId' not found.", "groupId"))
        val nextVisible = !group.visible
        _state.update { current ->
            val nextScenes = current.scenes.map { sc ->
                if (sc.id == sceneId) {
                    sc.copy(groups = sc.groups.map { g -> if (g.id == groupId) g.copy(visible = nextVisible) else g })
                } else {
                    sc
                }
            }
            val nextLayers = current.layers.map { l ->
                if (l.id in group.layerIds && !l.locked) l.copy(visible = nextVisible) else l
            }
            current.copy(
                scenes = nextScenes,
                layers = nextLayers,
                memoryPlan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(nextLayers),
            )
        }
        return TgkResult.Success(Unit)
    }

    fun setSceneTransition(sceneId: String, transition: SceneTransitionType, durationMs: Int) {
        _state.update { current ->
            current.copy(
                scenes = current.scenes.map { sc ->
                    if (sc.id == sceneId) {
                        sc.copy(transition = transition, transitionDurationMs = durationMs.coerceIn(0, 2000))
                    } else {
                        sc
                    }
                },
            )
        }
    }

    fun updateMediaPermissions(permissions: LocalMediaPermissionState) {
        _state.update { it.copy(permissions = permissions) }
    }

    fun evaluateAllSourcesCompatibility(): List<SourceCompatibilityReport> {
        val current = _state.value
        return current.layers.map { SourceCompatibilityManager.evaluate(it, current.permissions) }
    }

    fun applyPreset(presetId: CreatorStudioPresetId): CreatorStudioState {
        val bundle = buildPresetBundle(presetId)
        val nextLayers = bundle.layers
        val nextState = _state.value.copy(
            activeLandscapeSceneId = bundle.landscapeScene.id,
            activePortraitSceneId = bundle.portraitScene.id,
            scenes = listOf(bundle.landscapeScene, bundle.portraitScene),
            layers = nextLayers,
            activePreset = presetId,
            memoryPlan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(nextLayers),
        )
        _state.value = nextState
        return nextState
    }

    fun exportSnapshotJson(): String {
        val s = _state.value
        val snapshot = CreatorStudioSnapshot(
            savedAtEpochMs = clockEpochMs(),
            activeLandscapeSceneId = s.activeLandscapeSceneId,
            activePortraitSceneId = s.activePortraitSceneId,
            scenes = s.scenes,
            layers = s.layers,
        )
        return json.encodeToString(snapshot)
    }

    fun restoreSnapshotJson(rawJson: String): TgkResult<CreatorStudioSnapshot> {
        return runCatching {
            val decoded = json.decodeFromString<CreatorStudioSnapshot>(rawJson)
            require(decoded.scenes.isNotEmpty()) { "Snapshot must contain at least one scene." }
            _state.update { current ->
                current.copy(
                    activeLandscapeSceneId = decoded.activeLandscapeSceneId,
                    activePortraitSceneId = decoded.activePortraitSceneId,
                    scenes = decoded.scenes,
                    layers = decoded.layers,
                    memoryPlan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(decoded.layers),
                )
            }
            decoded
        }.fold(
            onSuccess = { TgkResult.Success(it) },
            onFailure = { err ->
                TgkResult.Failure(
                    TgkError.Validation(
                        code = "INVALID_CREATOR_SNAPSHOT",
                        userMessage = "Could not restore Creator Studio layout: ${err.message}",
                        field = "snapshot",
                    ),
                )
            },
        )
    }

    private fun clampLayer(layer: CreatorOverlayLayer): CreatorOverlayLayer =
        layer.copy(
            xPercent = layer.xPercent.coerceIn(0f, 95f),
            yPercent = layer.yPercent.coerceIn(0f, 95f),
            widthPercent = layer.widthPercent.coerceIn(5f, 100f),
            heightPercent = layer.heightPercent.coerceIn(5f, 100f),
            scale = layer.scale.coerceIn(0.25f, 2.5f),
            rotationDegrees = layer.rotationDegrees.coerceIn(-180f, 180f),
            opacity = layer.opacity.coerceIn(0f, 1f),
        )

    private data class PresetBundle(
        val landscapeScene: CreatorScene,
        val portraitScene: CreatorScene,
        val layers: List<CreatorOverlayLayer>,
    )

    private fun buildInitialState(): CreatorStudioState {
        val bundle = buildPresetBundle(CreatorStudioPresetId.GAMING)
        return CreatorStudioState(
            activeLandscapeSceneId = bundle.landscapeScene.id,
            activePortraitSceneId = bundle.portraitScene.id,
            scenes = listOf(bundle.landscapeScene, bundle.portraitScene),
            layers = bundle.layers,
            activePreset = CreatorStudioPresetId.GAMING,
            memoryPlan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(bundle.layers),
        )
    }

    private fun buildPresetBundle(presetId: CreatorStudioPresetId): PresetBundle {
        val (titleText, subtext, tickerText, transition) = when (presetId) {
            CreatorStudioPresetId.GAMING -> Quad(
                "TGK RANKED ARENA LIVE",
                "@tgkstudio · 60fps Zero-Drop",
                "NOW LIVE: Ranked Esports Session · Drop !loadout in chat · Follow @tgkstudio",
                SceneTransitionType.SLIDE_LEFT,
            )
            CreatorStudioPresetId.JUST_CHATTING -> Quad(
                "CREATOR LOUNGE · LIVE Q&A",
                "Topic: Building Mobile Live Studios",
                "ASK ANYTHING LIVE · YouTube + Facebook Unified Chat Active",
                SceneTransitionType.CROSSFADE,
            )
            CreatorStudioPresetId.RETRO_GAMING -> Quad(
                "RETRO ARCADE 16-BIT NIGHT",
                "CRT Frame · Chiptune Audio Bus",
                "HIGH SCORE RUN · Original CC0 Arcade Stingers Active · @tgkstudio",
                SceneTransitionType.WIPE_RIGHT,
            )
            CreatorStudioPresetId.TOURNAMENT -> Quad(
                "CHAMPIONSHIP FINALS · BO5",
                "TEAM ALPHA [2] — [1] TEAM OMEGA",
                "TOURNAMENT FEED: Grand Finals Map 4 · Multi-Angle RTMP Ingest Live",
                SceneTransitionType.STINGER_FLASH,
            )
            CreatorStudioPresetId.STARTING_SOON -> Quad(
                "STREAM STARTING SOON",
                "Audio & Multi-Platform Check Complete",
                "WELCOME TO TGK STUDIO · Broadcast goes live shortly · Scan QR to join Discord",
                SceneTransitionType.CROSSFADE,
            )
            CreatorStudioPresetId.BRB -> Quad(
                "BE RIGHT BACK",
                "Intermission · Licensed Synth Loop Playing",
                "SHORT BREAK · Stream remains live across YouTube & Facebook · Back in 3 minutes",
                SceneTransitionType.CROSSFADE,
            )
            CreatorStudioPresetId.ENDING -> Quad(
                "THANKS FOR WATCHING",
                "Next Stream Tomorrow · Subscribe @tgkstudio",
                "GG EVERYONE · Local MP4 VOD saved · Follow @tgkstudio for highlights",
                SceneTransitionType.CROSSFADE,
            )
        }

        val layers = listOf(
            CreatorOverlayLayer(
                id = "ov-${presetId.name.lowercase()}-logo",
                title = "Channel Brand Logo",
                sourceType = CreatorMediaSourceType.LOGO,
                textStyle = AnimatedTextStyle.CHANNEL_BRANDING,
                content = "TGK STUDIO",
                subtext = presetId.name.replace('_', ' '),
                xPercent = 3f,
                yPercent = 4f,
                widthPercent = 18f,
                heightPercent = 10f,
                zIndex = 0,
                entranceAnimation = EntranceAnimation.FADE_IN,
                exitAnimation = ExitAnimation.FADE_OUT,
            ),
            CreatorOverlayLayer(
                id = "ov-${presetId.name.lowercase()}-title",
                title = "Animated Stream Title",
                sourceType = CreatorMediaSourceType.TEXT,
                textStyle = AnimatedTextStyle.STREAM_TITLE,
                content = titleText,
                subtext = subtext,
                xPercent = 4f,
                yPercent = 74f,
                widthPercent = 48f,
                heightPercent = 13f,
                zIndex = 1,
                entranceAnimation = EntranceAnimation.SLIDE_LEFT,
                exitAnimation = ExitAnimation.SLIDE_RIGHT,
            ),
            CreatorOverlayLayer(
                id = "ov-${presetId.name.lowercase()}-ticker",
                title = "Scrolling Announcement Ticker",
                sourceType = CreatorMediaSourceType.TEXT,
                textStyle = AnimatedTextStyle.SCROLLING_TICKER,
                content = tickerText,
                xPercent = 0f,
                yPercent = 91f,
                widthPercent = 100f,
                heightPercent = 9f,
                zIndex = 2,
                entranceAnimation = EntranceAnimation.SLIDE_UP,
                exitAnimation = ExitAnimation.SLIDE_DOWN,
                loopAnimation = LoopAnimation.SCROLL_MARQUEE,
            ),
            CreatorOverlayLayer(
                id = "ov-${presetId.name.lowercase()}-qr",
                title = "Creator Social QR Code",
                sourceType = CreatorMediaSourceType.QR_CODE,
                content = "Scan to Follow",
                subtext = "@tgkstudio",
                qrPayload = "https://tgkstudio.app/@tgkstudio",
                xPercent = 82f,
                yPercent = 6f,
                widthPercent = 14f,
                heightPercent = 22f,
                zIndex = 3,
                entranceAnimation = EntranceAnimation.ZOOM_POP,
                exitAnimation = ExitAnimation.ZOOM_OUT,
            ),
            CreatorOverlayLayer(
                id = "ov-${presetId.name.lowercase()}-stinger",
                title = "Licensed CC0 Transition Stinger",
                sourceType = CreatorMediaSourceType.AUDIO_ASSET,
                content = "Synth Transition Chime (CC0)",
                assetUri = "bundled://tgk-cc0-audio/stinger.wav",
                visible = true,
                zIndex = 4,
                license = LicensedAssetCatalog.CC0_AUDIO_STINGER,
            ),
        )

        val ids = layers.map { it.id }
        val group = CreatorSourceGroup(
            id = "grp-${presetId.name.lowercase()}-brand",
            name = "Brand & Ticker Pack",
            layerIds = ids.take(3),
        )

        val landscapeScene = CreatorScene(
            id = "csc-${presetId.name.lowercase()}-16x9",
            name = "${presetId.name.replace('_', ' ')} · 16:9 Landscape",
            orientation = OrientationProfile.LANDSCAPE_16_9,
            transition = transition,
            layerIds = ids,
            groups = listOf(group),
            presetOrigin = presetId,
        )
        val portraitScene = CreatorScene(
            id = "csc-${presetId.name.lowercase()}-9x16",
            name = "${presetId.name.replace('_', ' ')} · 9:16 Portrait",
            orientation = OrientationProfile.PORTRAIT_9_16,
            transition = transition,
            layerIds = ids,
            groups = listOf(group.copy(id = "grp-${presetId.name.lowercase()}-brand-9x16")),
            presetOrigin = presetId,
        )
        return PresetBundle(landscapeScene, portraitScene, layers)
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
