package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.components.PrismPillChip
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.studio.OverlayLayerModel
import com.tgk.studio.domain.studio.OverlayMediaType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private fun boxWidthPx(l: OverlayLayerModel, frameW: Float) = frameW * l.widthPercent * l.scale / 100f
private fun boxHeightPx(l: OverlayLayerModel, frameH: Float) = frameH * l.heightPercent * l.scale / 100f

private fun hitTest(layers: List<OverlayLayerModel>, p: Offset, frameW: Float, frameH: Float): OverlayLayerModel? {
    val pad = 14f
    return layers.asReversed().firstOrNull { l ->
        if (l.locked) return@firstOrNull false
        val bw = boxWidthPx(l, frameW)
        val bh = boxHeightPx(l, frameH)
        val cx = frameW * l.positionXPercent / 100f + bw / 2f
        val cy = frameH * l.positionYPercent / 100f + bh / 2f
        val rad = Math.toRadians(-l.rotationDegrees.toDouble())
        val dx = p.x - cx
        val dy = p.y - cy
        val lx = dx * cos(rad) - dy * sin(rad)
        val ly = dx * sin(rad) + dy * cos(rad)
        abs(lx) <= bw / 2f + pad && abs(ly) <= bh / 2f + pad
    }
}

/**
 * Prism-style on-preview editor drawn over the 16:9 scene. Tap = select, one finger drag = move,
 * two fingers = resize + rotate. Single-finger drags that start on empty space are left alone so the page can scroll.
 */
@Composable
fun OverlayEditCanvas(
    layers: List<OverlayLayerModel>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onTransform: (dxPercent: Float, dyPercent: Float, zoom: Float, rotationDeg: Float) -> Unit,
    drawContent: Boolean,
    modifier: Modifier = Modifier,
    onGestureEnd: () -> Unit = {},
    /** Tap on the padlock drawn on a locked layer / the selected game screen toggles its lock. */
    onToggleLock: (String) -> Unit = {},
    showSafeZone: Boolean = false,
    guideVertical: Boolean = false,
    guideHorizontal: Boolean = false,
) {
    val onGestureEndNow by rememberUpdatedState(onGestureEnd)
    val onToggleLockNow by rememberUpdatedState(onToggleLock)
    val context = androidx.compose.ui.platform.LocalContext.current
    val bitmaps = remember { androidx.compose.runtime.mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(layers.map { it.id to it.assetUri }) {
        layers.filter { it.mediaType == OverlayMediaType.LOGO || it.mediaType == OverlayMediaType.IMAGE_PNG || it.mediaType == OverlayMediaType.ANIMATED_GIF }
            .forEach { l ->
                val key = l.id + "|" + l.assetUri
                if (bitmaps.containsKey(key)) return@forEach
                val bmp = withContext(Dispatchers.IO) {
                    runCatching {
                        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                        if (l.assetUri != null) {
                            android.graphics.BitmapFactory.decodeFile(l.assetUri, opts)
                        } else {
                            android.graphics.BitmapFactory.decodeResource(
                                context.resources,
                                com.tgk.studio.core.ui.R.drawable.tgk_logo,
                                opts,
                            )
                        }
                    }.getOrNull()
                }
                if (bmp != null) bitmaps[key] = bmp.asImageBitmap()
            }
    }
    val layersNow by rememberUpdatedState(layers)
    val selectedNow by rememberUpdatedState(selectedId)
    val onSelectNow by rememberUpdatedState(onSelect)
    val onTransformNow by rememberUpdatedState(onTransform)
    val slop = LocalViewConfiguration.current.touchSlop
    val cyan = TgkPalette.NeonCyan

    Canvas(
        modifier = modifier.clipToBounds().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                // Padlock on the box: tap = lock / unlock (a locked layer cannot be grabbed otherwise).
                val badge = 22.dp.toPx()
                val lockHit = layersNow.firstOrNull { l ->
                    if (!l.visible || !(l.locked || (l.mediaType == OverlayMediaType.SCREEN && l.id == selectedNow))) return@firstOrNull false
                    val bx = (w * l.positionXPercent / 100f + badge).coerceIn(badge, w - badge)
                    val by = (h * l.positionYPercent / 100f + badge).coerceIn(badge, h - badge)
                    abs(down.position.x - bx) <= badge && abs(down.position.y - by) <= badge
                }
                if (lockHit != null) {
                    onToggleLockNow(lockHit.id)
                    down.consume()
                    do {
                        val e = awaitPointerEvent(PointerEventPass.Main)
                        e.changes.forEach { it.consume() }
                    } while (e.changes.any { it.pressed })
                    return@awaitEachGesture
                }
                val hit = hitTest(layersNow, down.position, w, h)
                if (hit != null) onSelectNow(hit.id)
                var targeted = hit != null
                var pastSlop = false
                var travelled = 0f
                do {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    if (event.changes.any { it.isConsumed }) break
                    val multi = event.changes.count { it.pressed } > 1
                    val pan = event.calculatePan()
                    val zoom = event.calculateZoom()
                    val rot = event.calculateRotation()
                    if (!pastSlop) {
                        travelled += pan.getDistance()
                        if (multi || travelled > slop) pastSlop = true
                    }
                    if (pastSlop && !targeted && multi && selectedNow != null) targeted = true
                    if (pastSlop && targeted) {
                        onTransformNow(pan.x / w * 100f, pan.y / h * 100f, zoom, rot)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
                if (!pastSlop && hit == null) onSelectNow(null)
                onGestureEndNow()
            }
        },
    ) {
        if (showSafeZone) {
            // A 9:16 portrait output is the centre crop of this 16:9 scene: keep important things inside it.
            val zw = size.height * 9f / 16f
            drawRect(
                color = Color(0xFFB388FF),
                topLeft = Offset((size.width - zw) / 2f, 0f),
                size = Size(zw, size.height),
                style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
            )
        }
        val strokeW = 2.dp.toPx()
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        layersNow.forEachIndexed { idx, l ->
            val bw = boxWidthPx(l, size.width)
            val bh = boxHeightPx(l, size.height)
            val left = size.width * l.positionXPercent / 100f
            val top = size.height * l.positionYPercent / 100f
            val selected = l.id == selectedNow
            rotate(l.rotationDegrees, Offset(left + bw / 2f, top + bh / 2f)) {
                if (l.mediaType == OverlayMediaType.SCREEN || l.mediaType == OverlayMediaType.CHAT) {
                    if (drawContent) {
                        drawRect(if (l.mediaType == OverlayMediaType.CHAT) Color(0xFF2A1B3F) else Color(0xFF14233F), topLeft = Offset(left, top), size = Size(bw, bh), alpha = if (l.visible) 1f else 0.25f)
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.argb(170, 255, 255, 255)
                            textSize = (minOf(bw, bh) * 0.12f).coerceIn(10f, 40f)
                            textAlign = android.graphics.Paint.Align.CENTER
                        }
                        drawContext.canvas.nativeCanvas.drawText(if (l.mediaType == OverlayMediaType.CHAT) "Live chat" else "Screen capture", left + bw / 2f, top + bh / 2f, paint)
                    }
                } else if (drawContent) {
                    val bmp = bitmaps[l.id + "|" + l.assetUri]
                    if (bmp != null) {
                        // Same "contain" fit the stream renderer uses, so the editor matches the output.
                        val fit = minOf(bw / bmp.width, bh / bmp.height)
                        val dw = (bmp.width * fit).toInt().coerceAtLeast(1)
                        val dh = (bmp.height * fit).toInt().coerceAtLeast(1)
                        drawImage(
                            bmp,
                            dstOffset = androidx.compose.ui.unit.IntOffset((left + (bw - dw) / 2f).toInt(), (top + (bh - dh) / 2f).toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(dw, dh),
                            alpha = l.opacity,
                        )
                    } else if (l.mediaType == OverlayMediaType.TEXT || l.mediaType == OverlayMediaType.FACECAM) {
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.WHITE
                            alpha = (l.opacity * 255).toInt()
                            textSize = (bh * 0.42f).coerceAtLeast(10f)
                            isFakeBoldText = true
                            setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK)
                        }
                        drawContext.canvas.nativeCanvas.drawText(when (l.mediaType) { OverlayMediaType.FACECAM -> "[Facecam]"; else -> l.textContent }, left + 6f, top + bh * 0.55f, paint)
                        if (l.subtext.isNotBlank()) {
                            paint.textSize = (bh * 0.26f).coerceAtLeast(8f)
                            paint.isFakeBoldText = false
                            drawContext.canvas.nativeCanvas.drawText(l.subtext, left + 6f, top + bh * 0.9f, paint)
                        }
                    }
                }
                drawRect(
                    color = if (selected) cyan else Color.White.copy(alpha = 0.45f),
                    topLeft = Offset(left, top),
                    size = Size(bw, bh),
                    style = Stroke(width = if (selected) strokeW * 1.5f else strokeW / 2f, pathEffect = if (selected) null else dash),
                )
                if (selected) {
                    val r = 5.dp.toPx()
                    listOf(
                        Offset(left, top), Offset(left + bw, top),
                        Offset(left, top + bh), Offset(left + bw, top + bh),
                    ).forEach { drawCircle(cyan, radius = r, center = it) }
                }
            }
            // HTML widgets are real WebViews under this canvas. Cut a hole where an HTML layer sits IN FRONT of this
            // layer, so the stacking order in the editor matches the list (and the stream).
            if (drawContent) {
                layersNow.forEachIndexed { j, w ->
                    if (j > idx && w.visible && w.mediaType == OverlayMediaType.WEB && w.webSource.isNotBlank()) {
                        val wbw = boxWidthPx(w, size.width)
                        val wbh = boxHeightPx(w, size.height)
                        val wl = size.width * w.positionXPercent / 100f
                        val wt = size.height * w.positionYPercent / 100f
                        rotate(w.rotationDegrees, Offset(wl + wbw / 2f, wt + wbh / 2f)) {
                            drawRect(Color.Black, topLeft = Offset(wl, wt), size = Size(wbw, wbh), blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                        }
                    }
                }
            }
        }
        layersNow.forEach { l ->
            if (!l.visible || !(l.locked || (l.mediaType == OverlayMediaType.SCREEN && l.id == selectedNow))) return@forEach
            val r = 14.dp.toPx()
            val c = Offset(
                (size.width * l.positionXPercent / 100f + r * 1.5f).coerceIn(r * 1.5f, size.width - r * 1.5f),
                (size.height * l.positionYPercent / 100f + r * 1.5f).coerceIn(r * 1.5f, size.height - r * 1.5f),
            )
            drawCircle(Color(0xCC000000), radius = r, center = c)
            val bw = r * 0.9f
            val bh = r * 0.7f
            drawRoundRect(Color.White, topLeft = Offset(c.x - bw / 2f, c.y - bh / 4f), size = Size(bw, bh), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f))
            // Shackle: closed when locked, swung open when unlocked.
            val sx = if (l.locked) c.x - bw * 0.3f else c.x - bw * 0.3f + bw * 0.35f
            drawArc(Color.White, startAngle = 180f, sweepAngle = 180f, useCenter = false, topLeft = Offset(sx, c.y - bh * 0.95f), size = Size(bw * 0.6f, bh * 1.1f), style = Stroke(width = 2.dp.toPx() * 0.8f))
        }
        val guide = Color(0xFFFFEB3B)
        if (guideVertical) drawLine(guide, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), strokeWidth = 1.5.dp.toPx())
        if (guideHorizontal) drawLine(guide, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = 1.5.dp.toPx())
    }
}

/** Buttons + fine controls for the selected overlay (sits right under the preview, like Prism's editor bar). */
@Composable
fun OverlayToolbar(
    layers: List<OverlayLayerModel>,
    selectedId: String?,
    onAddText: () -> Unit,
    onAddImage: () -> Unit,
    onAddWeb: () -> Unit,
    onDuplicate: () -> Unit,
    onFront: () -> Unit,
    onBack: () -> Unit,
    onCenter: () -> Unit,
    onDelete: () -> Unit,
    onUpdate: (String, (OverlayLayerModel) -> OverlayLayerModel) -> Unit,
    modifier: Modifier = Modifier,
    showAddButtons: Boolean = true,
    onScreenFit: (fill: Boolean) -> Unit = {},
    onScreenShortBig: () -> Unit = {},
    /** True when editing the 9:16 portrait canvas (shows the Short Big 4:3 game box preset). */
    portraitCanvas: Boolean = false,
    /** The app is set to a Portrait game but this is the 16:9 frame: offer one tap to go back to a Landscape game. */
    showLandscapeHint: Boolean = false,
    onGameLandscape: () -> Unit = {},
    /** Text edits that must reach the 16:9 and the 9:16 canvas together (templates exist on both). */
    onUpdateBoth: (String, (OverlayLayerModel) -> OverlayLayerModel) -> Unit = onUpdate,
) {
    val selected = layers.firstOrNull { it.id == selectedId }
    val pad = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (selected == null) TgkI18n.t("Overlay edit: tap an overlay on the preview. Drag = move, two fingers = resize + rotate.", "Overlay edit: preview par kisi overlay ko tap karo. Drag = hilao, 2 ungli = bada/chhota + ghumao.")
            else "Selected: ${selected.title}",
            style = MaterialTheme.typography.labelSmall,
            color = if (selected == null) TgkPalette.TextSecondary else TgkPalette.NeonCyan,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showAddButtons) {
            PrismPillChip(label = "+ Text", selected = false, onClick = onAddText)
            PrismPillChip(label = "+ Image", selected = false, onClick = onAddImage)
            PrismPillChip(label = "+ Web URL", selected = false, onClick = onAddWeb)
            }
            if (selected != null && selected.mediaType == OverlayMediaType.SCREEN) {
                PrismPillChip(label = TgkI18n.t("Fit (whole game)", "Fit (poori game)"), selected = false, onClick = { onScreenFit(false) })
                if (portraitCanvas) {
                    PrismPillChip(label = TgkI18n.t("Short Big (banner fit)", "Short Big (badi game)"), selected = false, onClick = onScreenShortBig)
                }
                PrismPillChip(label = TgkI18n.t("Fill (crop to fill)", "Fill (bhar do)"), selected = false, onClick = { onScreenFit(true) })
                PrismPillChip(label = TgkI18n.t("Center", "Beech me"), selected = false, onClick = onCenter)
                if (showLandscapeHint) {
                    PrismPillChip(label = TgkI18n.t("Game: Landscape", "Game: Landscape karo"), selected = false, onClick = onGameLandscape)
                }
            } else if (selected != null) {
                PrismPillChip(label = "Copy", selected = false, onClick = onDuplicate)
                PrismPillChip(label = TgkI18n.t("Forward", "Aage"), selected = false, onClick = onFront)
                PrismPillChip(label = TgkI18n.t("Back", "Peeche"), selected = false, onClick = onBack)
                PrismPillChip(label = TgkI18n.t("Center", "Beech me"), selected = false, onClick = onCenter)
                OutlinedButton(onClick = onDelete, contentPadding = pad, border = BorderStroke(1.dp, TgkPalette.SignalCritical)) {
                    Text(TgkI18n.t("Delete", "Hatao"), color = TgkPalette.SignalCritical)
                }
            }
        }
        if (selected != null) {
            if (selected.mediaType == OverlayMediaType.TEXT) {
                val style = selected.textStyle
                val maxLen = if (style == com.tgk.studio.domain.creator.AnimatedTextStyle.SCROLLING_TICKER) 120 else 42
                OutlinedTextField(
                    value = selected.textContent,
                    onValueChange = { v -> onUpdateBoth(selected.id) { it.copy(textContent = v.take(maxLen), title = v.take(maxLen).ifBlank { it.title }) } },
                    label = {
                        Text(
                            when (style) {
                                com.tgk.studio.domain.creator.AnimatedTextStyle.STREAM_TITLE -> "Game ka naam"
                                com.tgk.studio.domain.creator.AnimatedTextStyle.LOWER_THIRD -> "Naam"
                                com.tgk.studio.domain.creator.AnimatedTextStyle.SCROLLING_TICKER -> "Chalta hua text"
                                else -> "Text"
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (style == com.tgk.studio.domain.creator.AnimatedTextStyle.STREAM_TITLE || style == com.tgk.studio.domain.creator.AnimatedTextStyle.LOWER_THIRD) {
                    OutlinedTextField(
                        value = selected.subtext,
                        onValueChange = { v -> onUpdateBoth(selected.id) { it.copy(subtext = v.take(30)) } },
                        label = { Text(if (style == com.tgk.studio.domain.creator.AnimatedTextStyle.STREAM_TITLE) "Chhota label (PLAYING)" else TgkI18n.t("Bottom line (channel)", "Neeche ki line (channel)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (selected.mediaType == OverlayMediaType.WEB) {
                val isHttpUrl = isValidOverlayUrl(selected.webSource)
                OutlinedTextField(
                    value = selected.webSource,
                    onValueChange = { v -> onUpdate(selected.id) { it.copy(webSource = v.trim().take(MAX_WEB_SOURCE_CHARS)) } },
                    label = { Text(TgkI18n.t("Overlay URL (https://...)", "Overlay link (https://...)")) },
                    singleLine = true,
                    isError = selected.webSource.isNotBlank() && !isHttpUrl,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (selected.webSource.isNotBlank() && !isHttpUrl) {
                    Text(
                        TgkI18n.t(
                            "Only hosted http(s) links are supported now. Replace this old HTML overlay with an https:// link or delete it.",
                            "Ab sirf hosted http(s) link chalta hai. Is purane HTML overlay ko https:// link se badlo ya delete karo.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                WebPreviewStatus.map[selected.id]?.let { status ->
                    Text(
                        status,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (status.startsWith("JS error") || status.startsWith("Page error") || status.startsWith("HTTP")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Prism-style banners: pin the widget across the full width at the top or bottom of the frame.
                // A whole-frame page (TV frame, chat box, ...) is designed in vw/vh units and needs the full frame.
                PrismPillChip(
                    label = TgkI18n.t("Full screen", "Poori screen"),
                    selected = false,
                    onClick = { onUpdate(selected.id) { it.copy(widthPercent = 100f, heightPercent = 100f, scale = 1f, positionXPercent = 0f, positionYPercent = 0f, rotationDegrees = 0f) } },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PrismPillChip(
                        label = TgkI18n.t("Top, full width", "Upar, poori width"),
                        selected = false,
                        onClick = { onUpdate(selected.id) { it.copy(widthPercent = 100f, scale = 1f, positionXPercent = 0f, positionYPercent = 0f, rotationDegrees = 0f) } },
                    )
                    PrismPillChip(
                        label = TgkI18n.t("Bottom, full width", "Neeche, poori width"),
                        selected = false,
                        onClick = { onUpdate(selected.id) { it.copy(widthPercent = 100f, scale = 1f, positionXPercent = 0f, positionYPercent = (100f - it.heightPercent).coerceAtLeast(0f), rotationDegrees = 0f) } },
                    )
                }
                LabeledSlider(TgkI18n.t("Height", "Unchai (height)"), selected.heightPercent, 5f..100f) { v ->
                    onUpdate(selected.id) { it.copy(heightPercent = v) }
                }
                Text(
                    TgkI18n.t("The web overlay link refreshes about once per second in the stream (for clock/alert/widget; not for video).", "Web overlay link stream me ~1 baar/second refresh hota hai (clock/alert/widget ke liye; video ke liye nahi)."),
                    style = MaterialTheme.typography.labelSmall,
                    color = TgkPalette.TextSecondary,
                )
            }
            LabeledSlider("Opacity", selected.opacity, 0f..1f) { v -> onUpdate(selected.id) { it.copy(opacity = v) } }
            LabeledSlider(TgkI18n.t("Rotation", "Ghumao (rotation)"), selected.rotationDegrees, -180f..180f) { v -> onUpdate(selected.id) { it.copy(rotationDegrees = v) } }
            if (selected.mediaType == OverlayMediaType.SCREEN) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0f, 90f, -90f, 180f).forEach { deg ->
                        PrismPillChip(label = "${deg.toInt()}°", selected = selected.rotationDegrees == deg, onClick = { onUpdate(selected.id) { it.copy(rotationDegrees = deg) } })
                    }
                }
                Text(
                    TgkI18n.t("Game screen: unlock to drag, two fingers to resize and rotate. 16:9 and 9:16 are set separately.", "Game screen: unlock karke drag karo, 2 ungli se bada/chhota aur ghumao. 16:9 aur 9:16 ka alag set hota hai."),
                    style = MaterialTheme.typography.labelSmall,
                    color = TgkPalette.TextSecondary,
                )
            }
            LabeledSlider("Size", selected.scale, 0.25f..2.5f) { v -> onUpdate(selected.id) { it.copy(scale = v) } }
        }
    }
}

/** Adds a hosted URL ("browser source") overlay using an http(s) link only. */
@Composable
fun WebOverlayDialog(
    onAdd: (title: String, source: String, widthPercent: Float, heightPercent: Float) -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(TgkI18n.t("Add Web overlay link", "Web overlay link add karo")) },
        text = {
            var title by remember { mutableStateOf("") }
            var url by remember { mutableStateOf("") }
            val trimmed = url.trim()
            val valid = isValidOverlayUrl(trimmed)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    TgkI18n.t(
                        "Paste a hosted overlay link (https://...). Raw HTML code and local HTML files were removed to keep the app light.",
                        "Apna hosted overlay link (https://...) paste karo. App halka rakhne ke liye HTML code aur local HTML file hata diye gaye hain.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(42) },
                    label = { Text(TgkI18n.t("Name (optional)", "Naam (optional)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it.take(MAX_WEB_SOURCE_CHARS) },
                    label = { Text(TgkI18n.t("Overlay URL (https://...)", "Overlay link (https://...)")) },
                    singleLine = true,
                    isError = trimmed.isNotEmpty() && !valid,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (trimmed.isNotEmpty() && !valid) {
                    Text(
                        TgkI18n.t("Link must start with https:// or http://", "Link https:// ya http:// se shuru hona chahiye"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                val label = title.trim().ifBlank { TgkI18n.t("Web overlay", "Web overlay") }
                OutlinedButton(
                    onClick = { onAdd(label, trimmed, 100f, 100f) },
                    enabled = valid,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(TgkI18n.t("Add full screen (100%)", "Poori screen par lagao (100%)")) }
                OutlinedButton(
                    onClick = { onAdd(label, trimmed, 100f, 28f) },
                    enabled = valid,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(TgkI18n.t("Add as top banner", "Upar banner ki tarah lagao")) }
            }
        },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Longest URL a web overlay keeps. */
const val MAX_WEB_SOURCE_CHARS = 4_096

/** True when [source] is an http(s) overlay link (raw HTML code is no longer supported). */
fun isValidOverlayUrl(source: String): Boolean {
    val s = source.trim()
    return s.startsWith("https://", ignoreCase = true) || s.startsWith("http://", ignoreCase = true)
}
