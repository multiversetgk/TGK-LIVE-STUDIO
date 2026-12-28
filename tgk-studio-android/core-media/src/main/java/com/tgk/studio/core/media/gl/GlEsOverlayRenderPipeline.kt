package com.tgk.studio.core.media.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import com.tgk.studio.domain.creator.AnimatedTextStyle
import com.tgk.studio.domain.creator.CreatorMediaSourceType
import com.tgk.studio.domain.creator.CreatorOverlayLayer
import com.tgk.studio.domain.creator.GifAndVideoMemoryOptimizer
import com.tgk.studio.domain.creator.LoopAnimation
import com.tgk.studio.domain.creator.MediaMemoryBudgetPlan
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hardware-accelerated OpenGL ES 2.0 multi-layer overlay & animated text renderer integrated
 * directly into [MultiTargetGlEsSceneCompositor].
 *
 * - Composites visible [CreatorOverlayLayer] items sorted by zIndex with alpha blending.
 * - Supports position (x/y), width/height bounds, scale, rotation, opacity, marquee scrolling,
 *   procedural QR matrix rasterization, and LRU texture cache eviction bounded by
 *   [GifAndVideoMemoryOptimizer].
 */
@Singleton
class GlEsOverlayRenderPipeline @Inject constructor() {

    private data class CachedGpuLayer(
        val layerId: String,
        val textureId: Int,
        val contentHash: Int,
        val lastUsedTimestampNs: Long,
    )

    /** Set by the compositor while a facecam is enabled; drawn for layers whose source type is CAMERA. */
    @Volatile var facecamSource: GlEsFacecamSource? = null

    @Volatile
    private var activeLayers: List<CreatorOverlayLayer> = emptyList()
    private var activePortraitLayers: List<CreatorOverlayLayer> = emptyList()

    @Volatile
    private var activeMemoryPlan: MediaMemoryBudgetPlan =
        GifAndVideoMemoryOptimizer.evaluateMemoryPlan(emptyList())

    private var overlayProgramId: Int = 0
    private val textureCache = ConcurrentHashMap<String, CachedGpuLayer>()
    private val modelMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    private val quadVertices: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_COORDS.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_COORDS)
            position(0)
        }

    private val quadTexCoords: FloatBuffer = ByteBuffer
        .allocateDirect(TEX_COORDS.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(TEX_COORDS)
            position(0)
        }

    fun updateLayers(
        layers: List<CreatorOverlayLayer>,
        budgetMb: Int = 64,
        portraitLayers: List<CreatorOverlayLayer> = layers,
    ) {
        activeLayers = layers.filter { it.visible && it.sourceType != CreatorMediaSourceType.SCREEN }.sortedBy { it.zIndex }
        activePortraitLayers = portraitLayers.filter { it.visible && it.sourceType != CreatorMediaSourceType.SCREEN }.sortedBy { it.zIndex }
        activeMemoryPlan = GifAndVideoMemoryOptimizer.evaluateMemoryPlan(activeLayers + activePortraitLayers, budgetMb)
    }

    fun currentMemoryPlan(): MediaMemoryBudgetPlan = activeMemoryPlan

    fun initOnGlThread() {
        if (overlayProgramId != 0) return
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, OVERLAY_VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, OVERLAY_FRAGMENT_SHADER)
        overlayProgramId = GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
        }
    }

    fun renderOverlaysOnGlThread(
        targetWidth: Int,
        targetHeight: Int,
        timestampNs: Long,
        /** true = draw only the layers *behind* the game screen (before it is drawn); false = the ones in front. */
        belowScreen: Boolean = false,
        /** zIndex of the game screen layer in this layout (-1 if it has none: everything is in front). */
        screenZ: Int = -1,
    ) {
        // Tall outputs (9:16) draw their own layout; wide outputs draw the 16:9 one.
        val all = if (targetHeight > targetWidth) activePortraitLayers else activeLayers
        val layers = all.filter { if (belowScreen) it.zIndex < screenZ else it.zIndex > screenZ }
        if (layers.isEmpty() || overlayProgramId == 0) return

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(overlayProgramId)

        val aPosition = GLES20.glGetAttribLocation(overlayProgramId, "aPosition")
        val aTexCoord = GLES20.glGetAttribLocation(overlayProgramId, "aTexCoord")
        val uMvpMatrix = GLES20.glGetUniformLocation(overlayProgramId, "uMvpMatrix")
        val uOpacity = GLES20.glGetUniformLocation(overlayProgramId, "uOpacity")
        val uTexOffsetX = GLES20.glGetUniformLocation(overlayProgramId, "uTexOffsetX")

        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quadVertices)
        GLES20.glEnableVertexAttribArray(aTexCoord)
        GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, quadTexCoords)

        for (layer in layers) {
            if (layer.sourceType == CreatorMediaSourceType.AUDIO_ASSET) continue
            val targetAspect = if (targetHeight > 0) targetWidth.toFloat() / targetHeight.toFloat() else 16f / 9f
            if (layer.sourceType == CreatorMediaSourceType.CAMERA) {
                val cam = facecamSource
                if (cam != null && cam.hasFrame) {
                    buildLayerTransformMatrix(layer, targetWidth, targetHeight)
                    val boxAspect = (layer.widthPercent * targetWidth) / (layer.heightPercent * targetHeight)
                    cam.draw(modelMatrix, layer.opacity, boxAspect)
                    // The camera used its own program; restore the overlay program state for the next layer.
                    GLES20.glUseProgram(overlayProgramId)
                    GLES20.glEnableVertexAttribArray(aPosition)
                    GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quadVertices)
                    GLES20.glEnableVertexAttribArray(aTexCoord)
                    GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, quadTexCoords)
                }
                continue
            }
            val textureId = ensureLayerTextureOnGlThread(layer, timestampNs, targetAspect, targetWidth)
            if (textureId == 0) continue

            buildLayerTransformMatrix(layer, targetWidth, targetHeight)

            val marqueeOffset = if (layer.loopAnimation == LoopAnimation.SCROLL_MARQUEE) {
                ((timestampNs / 1_000_000_000.0) * 0.14).rem(1.0).toFloat()
            } else {
                0f
            }

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, modelMatrix, 0)
            GLES20.glUniform1f(uOpacity, layer.opacity.coerceIn(0f, 1f))
            GLES20.glUniform1f(uTexOffsetX, marqueeOffset)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aTexCoord)
        GLES20.glDisable(GLES20.GL_BLEND)
        evictStaleTexturesOnGlThread(layers.map { it.id }.toSet())
    }

    fun releaseOnGlThread() {
        for (entry in textureCache.values) {
            if (entry.textureId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(entry.textureId), 0)
            }
        }
        textureCache.clear()
        gifMovies.clear()
        if (overlayProgramId != 0) {
            GLES20.glDeleteProgram(overlayProgramId)
            overlayProgramId = 0
        }
    }

    private fun buildLayerTransformMatrix(
        layer: CreatorOverlayLayer,
        targetWidth: Int,
        targetHeight: Int,
    ) {
        val aspect = if (targetHeight > 0) targetWidth.toFloat() / targetHeight.toFloat() else 16f / 9f
        val normW = (layer.widthPercent / 100f) * layer.scale
        val normH = (layer.heightPercent / 100f) * layer.scale
        val centerX = -1f + ((layer.xPercent / 100f) * 2f) + normW
        val centerY = 1f - ((layer.yPercent / 100f) * 2f) - normH

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, centerX, centerY, 0f)
        if (layer.rotationDegrees != 0f) {
            Matrix.scaleM(modelMatrix, 0, 1f / aspect, 1f, 1f)
            Matrix.rotateM(modelMatrix, 0, -layer.rotationDegrees, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, aspect, 1f, 1f)
        }
        Matrix.scaleM(modelMatrix, 0, normW, normH, 1f)
    }

    /** Width in output pixels the layer box really covers; overlays are drawn with at least that many pixels so they stay sharp. */
    private fun boxPixels(layer: CreatorOverlayLayer, targetWidth: Int): Float {
        val px = targetWidth.coerceAtLeast(1) * layer.widthPercent * layer.scale.coerceAtLeast(0.2f) / 100f
        // Low phone RAM: smaller textures (the size is part of the cache hash, so layers are redrawn smaller once).
        return if (MemorySaver.active) minOf(px, MemorySaver.MAX_BOX_PX) else px
    }

    private fun ensureLayerTextureOnGlThread(
        layer: CreatorOverlayLayer,
        timestampNs: Long,
        targetAspect: Float,
        targetWidth: Int,
    ): Int {
        val gifFrame = if (layer.sourceType == CreatorMediaSourceType.GIF) gifFrameIndex(layer.assetUri, timestampNs) else 0
        val contentHash = (layer.content + "|" + layer.subtext + "|" + (layer.qrPayload ?: "") + "|" + layer.sourceType.name + "|" + (layer.assetUri ?: "") + "|" + layer.widthPercent + "x" + layer.heightPercent + "|" + (targetAspect * 100f).toInt() + "|" + gifFrame + "|" + (layer.textStyle?.name ?: "") + "|" + styledTextPhase(layer, timestampNs) + "|" + (boxPixels(layer, targetWidth) / 32f).toInt()).hashCode()
        val cached = textureCache[layer.id]
        if (cached != null && cached.contentHash == contentHash) {
            textureCache[layer.id] = cached.copy(lastUsedTimestampNs = timestampNs)
            return cached.textureId
        }

        val texId = cached?.textureId ?: IntArray(1).also {
            GLES20.glGenTextures(1, it, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, it[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(
                GLES20.GL_TEXTURE_2D,
                GLES20.GL_TEXTURE_WRAP_S,
                if (layer.loopAnimation == LoopAnimation.SCROLL_MARQUEE) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE,
            )
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }[0]

        val bitmap = rasterizeLayerBitmap(layer, timestampNs, targetAspect, boxPixels(layer, targetWidth))
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()

        textureCache[layer.id] = CachedGpuLayer(layer.id, texId, contentHash, timestampNs)
        return texId
    }


    // ---- Animated GIF support (android.graphics.Movie decodes every GIF frame; we draw ~20 fps) ----
    private val gifMovies = HashMap<String, android.graphics.Movie?>()

    private fun gifMovie(path: String): android.graphics.Movie? = gifMovies.getOrPut(path) {
        runCatching { android.graphics.Movie.decodeFile(path) }.getOrNull()?.takeIf { it.width() > 0 && it.height() > 0 }
    }

    /** 0 for a still image; otherwise a changing number every [MemorySaver.gifStepMs] so the texture is refreshed. */
    private fun gifFrameIndex(path: String?, timestampNs: Long): Int {
        val movie = path?.let { gifMovie(it) } ?: return 0
        val duration = movie.duration()
        if (duration <= 0) return 0
        return (((timestampNs / 1_000_000L) % duration) / MemorySaver.gifStepMs()).toInt() + 1
    }

    private fun rasterizeGifFrame(layer: CreatorOverlayLayer, timestampNs: Long, targetAspect: Float, boxPx: Float): Bitmap? {
        if (layer.sourceType != CreatorMediaSourceType.GIF) return null
        val path = layer.assetUri?.takeIf { it.isNotBlank() } ?: return null
        val movie = gifMovie(path) ?: return null
        return runCatching {
            val duration = movie.duration()
            movie.setTime(if (duration > 0) ((timestampNs / 1_000_000L) % duration).toInt() else 0)
            val boxAspect = (layer.widthPercent * targetAspect) / layer.heightPercent
            val maxOutW = if (MemorySaver.active) MemorySaver.MAX_BOX_PX.toInt() else 1280
            val outW = boxPx.toInt().coerceIn(384, maxOutW)
            val outH = (outW / boxAspect).toInt().coerceIn(32, maxOutW)
            val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val scale = minOf(outW.toFloat() / movie.width(), outH.toFloat() / movie.height())
            // Movie.draw does no filtering when the canvas is scaled (hard, jagged pixels), so the frame is drawn at its
            // own size first and then scaled smoothly (bilinear) into the box.
            val frame = Bitmap.createBitmap(movie.width(), movie.height(), Bitmap.Config.ARGB_8888)
            movie.draw(Canvas(frame), 0f, 0f)
            val dw = movie.width() * scale
            val dh = movie.height() * scale
            canvas.drawBitmap(
                frame,
                null,
                RectF((outW - dw) / 2f, (outH - dh) / 2f, (outW + dw) / 2f, (outH + dh) / 2f),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG),
            )
            frame.recycle()
            out
        }.getOrNull()
    }

    /** Image overlays (PNG/JPEG/GIF first frame/logo) from a local file; null when not an image layer or unreadable. */
    private fun rasterizeImageLayer(layer: CreatorOverlayLayer, targetAspect: Float, boxPx: Float): Bitmap? {
        val path = layer.assetUri?.takeIf { it.isNotBlank() } ?: return null
        if (layer.sourceType !in setOf(
                CreatorMediaSourceType.PNG,
                CreatorMediaSourceType.JPEG,
                CreatorMediaSourceType.GIF,
                CreatorMediaSourceType.LOGO,
            )
        ) return null
        return runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val maxDecode = if (MemorySaver.active) 1024 else 2048
            while (bounds.outWidth / sample > maxDecode || bounds.outHeight / sample > maxDecode) sample *= 2
            val src = android.graphics.BitmapFactory.decodeFile(
                path,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
            // Box aspect on the frame this output actually has (16:9 or 9:16), so the image is not stretched.
            val boxAspect = (layer.widthPercent * targetAspect) / layer.heightPercent
            val maxOutW = if (MemorySaver.active) MemorySaver.MAX_BOX_PX.toInt() else 1280
            val outW = boxPx.toInt().coerceIn(384, maxOutW)
            val outH = (outW / boxAspect).toInt().coerceIn(32, maxOutW)
            val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val scale = minOf(outW.toFloat() / src.width, outH.toFloat() / src.height)
            val dw = src.width * scale
            val dh = src.height * scale
            val dst = RectF((outW - dw) / 2f, (outH - dh) / 2f, (outW + dw) / 2f, (outH + dh) / 2f)
            canvas.drawBitmap(src, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            src.recycle()
            out
        }.getOrNull()
    }

    /** Animation step of a styled text layer; part of the texture cache key so only animated looks are redrawn. */
    private fun styledTextPhase(layer: CreatorOverlayLayer, timestampNs: Long): Long {
        if (layer.sourceType != CreatorMediaSourceType.TEXT) return 0L
        val ms = timestampNs / 1_000_000L
        return when (layer.textStyle) {
            AnimatedTextStyle.LIVE_ANNOUNCEMENT -> (ms / 600L) % 2L
            AnimatedTextStyle.SCROLLING_TICKER -> ms / 66L
            else -> 0L
        }
    }

    /** Ready-made text looks: LIVE badge, Playing badge, subscribe pill, lower third and a scrolling ticker. */
    private fun rasterizeStyledText(layer: CreatorOverlayLayer, timestampNs: Long, targetAspect: Float, boxPx: Float): Bitmap {
        val boxAspect = ((layer.widthPercent * targetAspect) / layer.heightPercent).coerceIn(1f, 20f)
        val w = 640
        val h = (w / boxAspect).toInt().coerceIn(48, 480)
        // Drawn in a 640-unit-wide space, rasterised with up to 2x the pixels so wide pills stay sharp.
        val k = (boxPx / w).coerceIn(1f, 2f)
        val bmp = Bitmap.createBitmap((w * k).toInt(), (h * k).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(k, k)
        val r = h / 2f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; isFakeBoldText = true }
        val main = layer.content.ifBlank { layer.title }
        fun fitText(p: Paint, s: String, maxW: Float, startSize: Float) {
            p.textSize = startSize
            val tw = p.measureText(s)
            if (tw > maxW) p.textSize = startSize * maxW / tw
        }
        when (layer.textStyle) {
            AnimatedTextStyle.LIVE_ANNOUNCEMENT -> {
                fill.color = Color.parseColor("#E53935")
                canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, fill)
                val on = styledTextPhase(layer, timestampNs) == 0L
                fill.color = Color.argb(if (on) 255 else 70, 255, 255, 255)
                canvas.drawCircle(r + 4f, h / 2f, h * 0.17f, fill)
                fitText(text, main, w - (r * 2f + 20f), h * 0.5f)
                canvas.drawText(main, r * 2f + 6f, h / 2f + text.textSize * 0.35f, text)
            }
            AnimatedTextStyle.STREAM_TITLE -> {
                val tag = layer.subtext.ifBlank { "PLAYING" }
                val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B0E14"); isFakeBoldText = true }
                tagPaint.textSize = h * 0.36f
                val tagW = tagPaint.measureText(tag) + h * 0.7f
                fill.color = Color.parseColor("#DD0B0E14")
                canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, fill)
                fill.color = Color.parseColor("#00E5FF")
                canvas.drawRoundRect(RectF(0f, 0f, tagW, h.toFloat()), r, r, fill)
                canvas.drawText(tag, h * 0.35f, h / 2f + tagPaint.textSize * 0.35f, tagPaint)
                fitText(text, main, w - tagW - h * 0.6f, h * 0.5f)
                canvas.drawText(main, tagW + h * 0.3f, h / 2f + text.textSize * 0.35f, text)
            }
            AnimatedTextStyle.LOWER_THIRD -> {
                fill.color = Color.parseColor("#E60B0E14")
                canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h * 0.12f, h * 0.12f, fill)
                fill.color = Color.parseColor("#00E5FF")
                canvas.drawRect(0f, 0f, h * 0.1f, h.toFloat(), fill)
                val pad = h * 0.3f
                val hasSub = layer.subtext.isNotBlank()
                fitText(text, main, w - pad * 2f, h * (if (hasSub) 0.42f else 0.5f))
                canvas.drawText(main, pad, if (hasSub) h * 0.5f else h / 2f + text.textSize * 0.35f, text)
                if (hasSub) {
                    val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#00E5FF") }
                    fitText(sub, layer.subtext, w - pad * 2f, h * 0.27f)
                    canvas.drawText(layer.subtext, pad, h * 0.82f, sub)
                }
            }
            AnimatedTextStyle.SCROLLING_TICKER -> {
                fill.color = Color.parseColor("#DD0B0E14")
                canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, fill)
                text.textSize = h * 0.5f
                val tw = text.measureText(main)
                val travel = w + tw
                val x = w - ((styledTextPhase(layer, timestampNs) * 5L) % travel.toLong().coerceAtLeast(1L))
                canvas.save()
                canvas.clipRect(r * 0.5f, 0f, w - r * 0.5f, h.toFloat())
                canvas.drawText(main, x.toFloat(), h / 2f + text.textSize * 0.35f, text)
                canvas.restore()
            }
            else -> {
                // CHANNEL_BRANDING, SOCIAL_USERNAME and anything else: bright call-to-action pill.
                fill.shader = android.graphics.LinearGradient(0f, 0f, w.toFloat(), 0f, Color.parseColor("#8B5CF6"), Color.parseColor("#2979FF"), android.graphics.Shader.TileMode.CLAMP)
                canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, fill)
                fitText(text, main, w - h * 0.8f, h * 0.52f)
                canvas.drawText(main, (w - text.measureText(main)) / 2f, h / 2f + text.textSize * 0.35f, text)
            }
        }
        return bmp
    }

    /** Draws the newest chat lines, bottom-aligned, in a box that has the same aspect ratio as the layer on screen. */
    private fun rasterizeChat(layer: CreatorOverlayLayer, targetAspect: Float, boxPx: Float): Bitmap {
        val boxAspect = ((layer.widthPercent * targetAspect) / layer.heightPercent).coerceIn(0.3f, 4f)
        val w = 640
        val h = (w / boxAspect).toInt().coerceIn(160, 1400)
        val k = (boxPx / w).coerceIn(1f, 2f)
        val bmp = Bitmap.createBitmap((w * k).toInt(), (h * k).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(k, k)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#990B0E14") }
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 18f, 18f, bg)
        val pad = 16f
        val textW = (w - 2 * pad).toInt()
        val namePaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00E5FF"); textSize = 26f; isFakeBoldText = true
        }
        val textPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 26f
        }
        val lines = layer.content.split('\n').filter { it.isNotBlank() }
        val layouts = lines.map { line ->
            val name = line.substringBefore('\t', "")
            val msg = line.substringAfter('\t', line)
            val sb = android.text.SpannableStringBuilder()
            if (name.isNotEmpty()) {
                sb.append(name).append("  ")
                sb.setSpan(android.text.style.ForegroundColorSpan(Color.parseColor("#00E5FF")), 0, name.length, 0)
                sb.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, name.length, 0)
            }
            sb.append(msg)
            @Suppress("DEPRECATION")
            android.text.StaticLayout(sb, textPaint, textW, android.text.Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false)
        }
        if (layouts.isEmpty()) {
            canvas.drawText("Live chat yahan dikhegi", pad, h / 2f, namePaint)
            return bmp
        }
        // Newest at the bottom: walk from the last message upwards until the box is full.
        var bottom = h - pad
        for (lay in layouts.asReversed()) {
            val top = bottom - lay.height
            if (top < pad * 0.5f) break
            canvas.save()
            canvas.translate(pad, top)
            lay.draw(canvas)
            canvas.restore()
            bottom = top - 10f
        }
        return bmp
    }

    private fun rasterizeLayerBitmap(layer: CreatorOverlayLayer, timestampNs: Long, targetAspect: Float, boxPx: Float): Bitmap {
        rasterizeGifFrame(layer, timestampNs, targetAspect, boxPx)?.let { return it }
        if (layer.sourceType == CreatorMediaSourceType.CHAT) return rasterizeChat(layer, targetAspect, boxPx)
        if (layer.sourceType == CreatorMediaSourceType.TEXT && layer.textStyle != null) return rasterizeStyledText(layer, timestampNs, targetAspect, boxPx)
        rasterizeImageLayer(layer, targetAspect, boxPx)?.let { return it }
        val w = if (layer.sourceType == CreatorMediaSourceType.QR_CODE) 256 else 512
        val h = if (layer.sourceType == CreatorMediaSourceType.QR_CODE) 256 else 160
        // Plain text/title cards are drawn in a 512x160 space and rasterised with up to 2.5x the pixels, not stretched.
        val k = if (layer.sourceType == CreatorMediaSourceType.QR_CODE) 1f else (boxPx / w).coerceIn(1f, 2.5f)
        val bmp = Bitmap.createBitmap((w * k).toInt(), (h * k).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(k, k)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DC0B0E14")
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (layer.textStyle) {
                AnimatedTextStyle.SCROLLING_TICKER -> Color.parseColor("#8B5CF6")
                AnimatedTextStyle.LIVE_ANNOUNCEMENT -> Color.parseColor("#F59E0B")
                else -> Color.parseColor("#00E5FF")
            }
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawRoundRect(RectF(4f, 4f, w - 4f, h - 4f), 14f, 14f, bgPaint)
        canvas.drawRoundRect(RectF(4f, 4f, w - 4f, h - 4f), 14f, 14f, borderPaint)

        if (layer.sourceType == CreatorMediaSourceType.QR_CODE) {
            drawDeterministicQrMatrix(canvas, layer.qrPayload ?: layer.content, w)
        } else {
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 32f
                isFakeBoldText = true
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#00E5FF")
                textSize = 22f
            }
            canvas.drawText(layer.content.ifBlank { layer.title }.take(42), 24f, 68f, titlePaint)
            if (layer.subtext.isNotBlank()) {
                canvas.drawText(layer.subtext.take(48), 24f, 114f, subPaint)
            }
        }
        return bmp
    }

    private fun drawDeterministicQrMatrix(canvas: Canvas, payload: String, sizePx: Int) {
        val grid = 15
        val margin = 24f
        val cell = (sizePx - margin * 2f) / grid
        val paint = Paint().apply { color = Color.WHITE }
        var seed = payload.hashCode()
        for (r in 0 until grid) {
            for (c in 0 until grid) {
                val isFinder = (r < 4 && c < 4) || (r < 4 && c >= grid - 4) || (r >= grid - 4 && c < 4)
                seed = seed * 1664525 + 1013904223
                val filled = isFinder || ((seed ushr 24) and 1) == 1
                if (filled) {
                    canvas.drawRect(
                        margin + c * cell,
                        margin + r * cell,
                        margin + (c + 1) * cell - 1f,
                        margin + (r + 1) * cell - 1f,
                        paint,
                    )
                }
            }
        }
    }

    private fun evictStaleTexturesOnGlThread(liveIds: Set<String>) {
        val iterator = textureCache.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in liveIds) {
                GLES20.glDeleteTextures(1, intArrayOf(entry.value.textureId), 0)
                iterator.remove()
            }
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    private companion object {
        val QUAD_COORDS = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val TEX_COORDS = floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)

        const val OVERLAY_VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vTexCoord = aTexCoord;
            }
        """

        const val OVERLAY_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D sTexture;
            uniform float uOpacity;
            uniform float uTexOffsetX;
            void main() {
                vec2 uv = vec2(fract(vTexCoord.x + uTexOffsetX), vTexCoord.y);
                vec4 texel = texture2D(sTexture, uv);
                gl_FragColor = vec4(texel.rgb, texel.a * uOpacity);
            }
        """
    }
}
