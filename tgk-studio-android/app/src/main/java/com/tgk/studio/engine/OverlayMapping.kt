package com.tgk.studio.engine

import com.tgk.studio.domain.creator.CreatorMediaSourceType
import com.tgk.studio.domain.creator.CreatorOverlayLayer
import com.tgk.studio.domain.studio.OverlayLayerModel
import com.tgk.studio.domain.studio.OverlayMediaType

/** Maps the user-editable overlay layers to what the GL overlay renderer draws. */
object OverlayMapping {
    fun toCreatorLayers(layers: List<OverlayLayerModel>): List<CreatorOverlayLayer> =
        layers.mapIndexed { index, l ->
            CreatorOverlayLayer(
                id = l.id,
                title = l.title,
                sourceType = when (l.mediaType) {
                    OverlayMediaType.TEXT -> CreatorMediaSourceType.TEXT
                    OverlayMediaType.LOGO -> CreatorMediaSourceType.LOGO
                    OverlayMediaType.IMAGE_PNG -> CreatorMediaSourceType.PNG
                    OverlayMediaType.ANIMATED_GIF -> CreatorMediaSourceType.GIF
                },
                content = l.textContent,
                subtext = l.subtext,
                assetUri = l.assetUri,
                xPercent = l.positionXPercent,
                yPercent = l.positionYPercent,
                scale = l.scale,
                rotationDegrees = l.rotationDegrees,
                opacity = l.opacity,
                visible = l.visible,
                zIndex = index,
            )
        }
}
