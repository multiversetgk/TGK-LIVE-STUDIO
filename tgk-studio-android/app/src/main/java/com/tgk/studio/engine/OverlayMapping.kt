package com.tgk.studio.engine

import android.content.Context
import com.tgk.studio.R
import com.tgk.studio.domain.creator.CreatorMediaSourceType
import com.tgk.studio.domain.creator.AnimatedTextStyle
import com.tgk.studio.domain.creator.CreatorOverlayLayer
import com.tgk.studio.domain.interaction.AnimatedTextTemplateId
import com.tgk.studio.domain.interaction.LiveEffectsState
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
            val bmp = android.graphics.BitmapFactory.decodeResource(
                context.resources,
                com.tgk.studio.core.ui.R.drawable.tgk_logo,
            ) ?: return@runCatching null
            f.outputStream().use { out -> bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, out) }
            bmp.recycle()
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
                    l.mediaType == OverlayMediaType.WEB -> webSnapshots[idPrefix + l.id]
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
                visible = l.visible && (l.mediaType != OverlayMediaType.WEB || webSnapshots.containsKey(idPrefix + l.id)),
                zIndex = index,
            )
        }

    /**
     * Turns the Effects tab's active stickers and the text template into overlay layers, so they are drawn by the same
     * pass as the user's own overlays (and so reach both the 16:9 and the 9:16 stream).
     */
    fun effectLayers(effects: LiveEffectsState, portrait: Boolean, idPrefix: String = "", firstZ: Int = 0): List<CreatorOverlayLayer> {
        val out = ArrayList<CreatorOverlayLayer>()
        var z = firstZ
        fun add(id: String, title: String, style: AnimatedTextStyle, content: String, sub: String, x: Float, y: Float, w: Float, h: Float) {
            out += CreatorOverlayLayer(
                id = idPrefix + id, title = title, sourceType = CreatorMediaSourceType.TEXT, textStyle = style,
                content = content, subtext = sub,
                xPercent = x.coerceIn(0f, 100f - w), yPercent = y.coerceIn(0f, 100f - h),
                widthPercent = w, heightPercent = h, zIndex = z++,
            )
        }
        val sw = if (portrait) 36f else 18f
        val sh = if (portrait) 6f else 7f
        effects.stickers.filter { it.active }.forEach { stk ->
            val (style, text) = when (stk.stickerKey) {
                "on_air_pulse" -> AnimatedTextStyle.LIVE_ANNOUNCEMENT to "ON AIR"
                "tgk_bolt" -> AnimatedTextStyle.CHANNEL_BRANDING to "\u26A1 TGK"
                "victory_crown" -> AnimatedTextStyle.CHANNEL_BRANDING to "\uD83D\uDC51 VICTORY"
                "gg_spark" -> AnimatedTextStyle.CHANNEL_BRANDING to "GG \u2728"
                else -> AnimatedTextStyle.CHANNEL_BRANDING to stk.label
            }
            add("fx-${stk.id}", stk.label, style, text, "", stk.x * 100f - sw / 2f, stk.y * 100f - sh / 2f, sw, sh)
        }
        val t = effects.textTemplate
        if (t.visible && t.headline.isNotBlank()) {
            val ticker = t.templateId == AnimatedTextTemplateId.BREAKING_NEWS_TICKER
            val style = when (t.templateId) {
                AnimatedTextTemplateId.HYPE_BANNER -> AnimatedTextStyle.LIVE_ANNOUNCEMENT
                AnimatedTextTemplateId.BREAKING_NEWS_TICKER -> AnimatedTextStyle.SCROLLING_TICKER
                AnimatedTextTemplateId.GOAL_PROGRESS_CARD, AnimatedTextTemplateId.COUNTDOWN_SLATE -> AnimatedTextStyle.STREAM_TITLE
                AnimatedTextTemplateId.SHOUTOUT_POPUP -> AnimatedTextStyle.CHANNEL_BRANDING
                AnimatedTextTemplateId.CREATOR_LOWER_THIRD -> AnimatedTextStyle.LOWER_THIRD
            }
            val tag = when (t.templateId) {
                AnimatedTextTemplateId.GOAL_PROGRESS_CARD -> "GOAL"
                AnimatedTextTemplateId.COUNTDOWN_SLATE -> "SOON"
                else -> t.subtext
            }
            val sub = if (style == AnimatedTextStyle.STREAM_TITLE) tag else t.subtext
            if (ticker) {
                add("fx-text", "Text template", style, (t.headline + "   " + t.subtext).trim(), "", 3f, if (portrait) 92f else 90f, 94f, if (portrait) 5f else 7f)
            } else if (portrait) {
                add("fx-text", "Text template", style, t.headline, sub, 5f, 80f, 90f, 8f)
            } else {
                add("fx-text", "Text template", style, t.headline, sub, 5f, 78f, 45f, 14f)
            }
        }
        return out
    }
}
