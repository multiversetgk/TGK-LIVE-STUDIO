package com.tgk.studio.engine

import android.content.Context
import com.tgk.studio.R
import com.tgk.studio.domain.creator.CreatorMediaSourceType
import com.tgk.studio.domain.creator.CreatorOverlayLayer
import com.tgk.studio.domain.studio.OverlayLayerModel
import com.tgk.studio.domain.studio.OverlayMediaType
import java.io.File

/** Maps the user-editable overlay layers to what the GL overlay renderer draws. */
object OverlayMapping {
    private const val BRAND_LOGO_LAYER_ID = "ov-logo"

    /** Copies the bundled TGK logo to app storage once so the GL renderer can load it as an image. */
    fun ensureBrandLogo(context: Context): String? = runCatching {
        val dir = File(context.filesDir, "overlays").apply { mkdirs() }
        val f = File(dir, "tgk_logo.png")
        if (!f.exists() || f.length() == 0L) {
            context.resources.openRawResource(R.raw.tgk_logo).use { input ->
                f.outputStream().use { out -> input.copyTo(out) }
            }
        }
        f.absolutePath
    }.getOrNull()

    fun toCreatorLayers(
        layers: List<OverlayLayerModel>,
        brandLogoPath: String?,
        webSnapshots: Map<String, String> = emptyMap(),
        /** Prefix for output ids so the two canvases never share cached textures. */
        idPrefix: String = "",
    ): List<CreatorOverlayLayer> =
        layers.mapIndexed { index, l ->
            val isBrandLogo = l.id == BRAND_LOGO_LAYER_ID && brandLogoPath != null && l.assetUri == null
            CreatorOverlayLayer(
                id = idPrefix + l.id,
                title = l.title,
                sourceType = when {
                    isBrandLogo -> CreatorMediaSourceType.PNG
                    else -> when (l.mediaType) {
                        OverlayMediaType.TEXT -> CreatorMediaSourceType.TEXT
                        OverlayMediaType.LOGO -> CreatorMediaSourceType.LOGO
                        OverlayMediaType.IMAGE_PNG -> CreatorMediaSourceType.PNG
                        OverlayMediaType.ANIMATED_GIF -> CreatorMediaSourceType.GIF
                        OverlayMediaType.WEB -> CreatorMediaSourceType.PNG
                        OverlayMediaType.FACECAM -> CreatorMediaSourceType.CAMERA
                        OverlayMediaType.SCREEN -> CreatorMediaSourceType.SCREEN
                        OverlayMediaType.CHAT -> CreatorMediaSourceType.CHAT
                    }
                },
                content = l.textContent,
                textStyle = l.textStyle,
                subtext = l.subtext,
                assetUri = when {
                    isBrandLogo -> brandLogoPath
                    l.mediaType == OverlayMediaType.WEB -> webSnapshots[l.id]
                    else -> l.assetUri
                },
                xPercent = l.positionXPercent,
                yPercent = l.positionYPercent,
                widthPercent = l.widthPercent,
                heightPercent = l.heightPercent,
                scale = l.scale,
                rotationDegrees = l.rotationDegrees,
                opacity = l.opacity,
                // A web layer has nothing to draw until its first snapshot exists.
                visible = l.visible && (l.mediaType != OverlayMediaType.WEB || webSnapshots.containsKey(l.id)),
                zIndex = index,
            )
        }
}
