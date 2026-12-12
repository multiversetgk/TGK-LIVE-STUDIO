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
            context.resources.openRawResource(R.drawable.tgk_logo).use { input ->
                f.outputStream().use { out -> input.copyTo(out) }
            }
        }
        f.absolutePath
    }.getOrNull()

    fun toCreatorLayers(layers: List<OverlayLayerModel>, brandLogoPath: String?): List<CreatorOverlayLayer> =
        layers.mapIndexed { index, l ->
            val isBrandLogo = l.id == BRAND_LOGO_LAYER_ID && brandLogoPath != null && l.assetUri == null
            CreatorOverlayLayer(
                id = l.id,
                title = l.title,
                sourceType = when {
                    isBrandLogo -> CreatorMediaSourceType.PNG
                    else -> when (l.mediaType) {
                        OverlayMediaType.TEXT -> CreatorMediaSourceType.TEXT
                        OverlayMediaType.LOGO -> CreatorMediaSourceType.LOGO
                        OverlayMediaType.IMAGE_PNG -> CreatorMediaSourceType.PNG
                        OverlayMediaType.ANIMATED_GIF -> CreatorMediaSourceType.GIF
                    }
                },
                content = l.textContent,
                subtext = l.subtext,
                assetUri = if (isBrandLogo) brandLogoPath else l.assetUri,
                xPercent = l.positionXPercent,
                yPercent = l.positionYPercent,
                widthPercent = l.widthPercent,
                heightPercent = l.heightPercent,
                scale = l.scale,
                rotationDegrees = l.rotationDegrees,
                opacity = l.opacity,
                visible = l.visible,
                zIndex = index,
            )
        }
}
