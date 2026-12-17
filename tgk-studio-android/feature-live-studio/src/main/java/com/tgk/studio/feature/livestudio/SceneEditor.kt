package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.studio.OverlayLayerModel
import com.tgk.studio.domain.studio.OverlayMediaType
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private enum class EditorTab { LAYERS, ADD }

/**
 * Full-screen scene editor modelled on Prism's "Scene editing": the canvas on top (drag, corner handle to
 * resize/rotate, X to delete, centre snap lines), with "Layers" and "Add source" panels below.
 */
@Composable
fun SceneEditorDialog(
    viewModel: LiveStudioViewModel,
    state: LiveStudioUiState,
    onPickImage: () -> Unit,
    onClose: () -> Unit,
) {
    var tab by remember { mutableStateOf(EditorTab.LAYERS) }
    val canvas by viewModel.editingCanvas.collectAsStateWithLifecycle()
    val portrait = canvas == com.tgk.studio.domain.studio.OverlayCanvas.PORTRAIT
    var showWebDialog by remember { mutableStateOf(false) }
    val selectedId = state.controls.selectedOverlayId
    val layers = state.overlayLayers
    val visible = layers.filter { it.visible }

    if (showWebDialog) {
        WebOverlayDialog(
            onAdd = { t, src, w, h -> viewModel.addWebOverlay(t, src, w, h); showWebDialog = false; tab = EditorTab.LAYERS },
            onDismiss = { showWebDialog = false },
        )
    }

    // Leaving the editor always goes back to the 16:9 layout that the Live screen's inline editor works on.
    DisposableEffect(Unit) {
        onDispose { viewModel.setEditingCanvas(com.tgk.studio.domain.studio.OverlayCanvas.LANDSCAPE) }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(TgkPalette.Background)
                .systemBarsPadding()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onClose) { Text(TgkI18n.t("< Done", "< Ho gaya"), color = TgkPalette.NeonCyan) }
                val canUndo by viewModel.canUndoOverlay.collectAsStateWithLifecycle()
                val canRedo by viewModel.canRedoOverlay.collectAsStateWithLifecycle()
                TextButton(onClick = viewModel::undoOverlay, enabled = canUndo) {
                    Text(TgkI18n.t("Undo", "Wapas"), color = if (canUndo) TgkPalette.NeonCyan else TgkPalette.TextSecondary)
                }
                TextButton(onClick = viewModel::redoOverlay, enabled = canRedo) {
                    Text(TgkI18n.t("Redo", "Aage"), color = if (canRedo) TgkPalette.NeonCyan else TgkPalette.TextSecondary)
                }
                Text(TgkI18n.t("Scene edit", "Scene edit"), style = MaterialTheme.typography.titleMedium, color = TgkPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = viewModel::copyLayoutToOtherCanvas) {
                    Text(if (portrait) TgkI18n.t("Copy > 16:9", "16:9 me copy") else TgkI18n.t("Copy > 9:16", "9:16 me copy"), color = TgkPalette.NeonCyan)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TabButton("16:9 Landscape", !portrait) { viewModel.setEditingCanvas(com.tgk.studio.domain.studio.OverlayCanvas.LANDSCAPE) }
                TabButton("9:16 Portrait", portrait) { viewModel.setEditingCanvas(com.tgk.studio.domain.studio.OverlayCanvas.PORTRAIT) }
            }

            // ---- Canvas ----
            BoxWithConstraints(
                modifier = Modifier
                    .then(if (portrait) Modifier.fillMaxHeight(0.52f).align(Alignment.CenterHorizontally) else Modifier.fillMaxWidth())
                    .aspectRatio(if (portrait) 9f / 16f else 16f / 9f)
                    .background(Color(0xFF0B1730)),
            ) {
                val density = LocalDensity.current
                val wPx = with(density) { maxWidth.toPx() }
                val hPx = with(density) { maxHeight.toPx() }
                if (state.isMasterRunning) {
                    ScenePreviewSurface(
                        previewId = if (portrait) "editor-portrait" else "editor",
                        controller = viewModel.previewController,
                        sceneRunning = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        TgkI18n.t("The screen or camera will show here once Live/Record starts.\nFor now, set the overlay positions.", "Live/Record shuru hone par yahan screen ya camera dikhega.\nAbhi overlays ki jagah set karo."),
                        style = MaterialTheme.typography.labelSmall,
                        color = TgkPalette.TextSecondary,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                }
                OverlayEditCanvas(
                    layers = visible,
                    selectedId = selectedId,
                    onSelect = viewModel::selectOverlay,
                    onTransform = viewModel::transformSelectedOverlay,
                    drawContent = !state.isMasterRunning,
                    onGestureEnd = viewModel::endOverlayGesture,
                    onToggleLock = viewModel::toggleOverlayLock,
                    guideVertical = state.controls.snapGuideVertical,
                    guideHorizontal = state.controls.snapGuideHorizontal,
                    modifier = Modifier.fillMaxSize(),
                )
                val sel = visible.firstOrNull { it.id == selectedId && !it.locked }
                if (sel != null) {
                    SelectionHandles(
                        layer = sel,
                        frameW = wPx,
                        frameH = hPx,
                        onDelete = { viewModel.removeOverlay(sel.id) },
                        onTransform = viewModel::transformSelectedOverlay,
                        onEnd = viewModel::endOverlayGesture,
                    )
                }
            }
            Text(
                TgkI18n.t("${if (portrait) "9:16" else "16:9"} has its own layout. Drag = move · corner handle = resize + rotate · yellow line = centre", "${if (portrait) "9:16" else "16:9"} ka layout alag hai. Drag = hilao · kone ka handle = bada/chhota + ghumao · peeli line = center"),
                style = MaterialTheme.typography.labelSmall,
                color = TgkPalette.TextSecondary,
            )

            // ---- Panels ----
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TabButton(TgkI18n.t("Layers (${layers.size})", "Layers (${layers.size})"), tab == EditorTab.LAYERS) { tab = EditorTab.LAYERS }
                TabButton(TgkI18n.t("+ Add source", "+ Source jodo"), tab == EditorTab.ADD) { tab = EditorTab.ADD }
            }
            when (tab) {
                EditorTab.ADD -> AddSourcePanel(
                    onText = { viewModel.addTextOverlay(TgkI18n.t("My text", "Mera text")); tab = EditorTab.LAYERS },
                    onWeb = { showWebDialog = true },
                    onImage = { onPickImage(); tab = EditorTab.LAYERS },
                    onLogo = { viewModel.addBrandLogo(); tab = EditorTab.LAYERS },
                    onFacecam = { viewModel.setFacecam(true); tab = EditorTab.LAYERS },
                    onTemplate = { viewModel.addOverlayTemplate(it); tab = EditorTab.LAYERS },
                )
                EditorTab.LAYERS -> LayersPanel(
                    layers = layers,
                    selectedId = selectedId,
                    viewModel = viewModel,
                )
            }
        }
    }
}

@Composable
private fun TabButton(label: String, active: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, if (active) TgkPalette.NeonCyan else TgkPalette.BorderHairline),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
    ) { Text(label, color = if (active) TgkPalette.NeonCyan else TgkPalette.TextSecondary) }
}

@Composable
private fun AddSourcePanel(
    onText: () -> Unit,
    onWeb: () -> Unit,
    onImage: () -> Unit,
    onLogo: () -> Unit,
    onFacecam: () -> Unit,
    onTemplate: (com.tgk.studio.domain.creator.AnimatedTextStyle) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SourceRow("Text", TgkI18n.t("Name, score, anything you like", "Naam, score, kuch bhi likho"), onText)
        SourceRow("Web (HTML)", TgkI18n.t("Clock, timer, banner or your own URL/HTML", "Clock, timer, banner ya apna URL/HTML"), onWeb)
        SourceRow("Image", "Gallery se PNG/JPG (frame, logo, sticker)", onImage)
        SourceRow("TGK Logo", TgkI18n.t("Put the TGK logo back", "TGK logo wapas lagao"), onLogo)
        SourceRow("Facecam", TgkI18n.t("Your camera over the game (front/back)", "Apna camera game ke upar (front/back)"), onFacecam)
        Text(TgkI18n.t("Ready templates (applied to both canvases)", "Ready templates (dono canvas me lagte hain)"), style = MaterialTheme.typography.labelMedium, color = TgkPalette.NeonCyan)
        SourceRow("Playing: game badge", "Aap kaunsa game khel rahe ho", { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.STREAM_TITLE) })
        SourceRow("LIVE badge (blink)", TgkI18n.t("Red LIVE tag that blinks", "Laal LIVE tag, blink karta hai"), { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.LIVE_ANNOUNCEMENT) })
        SourceRow("Subscribe / Follow", TgkI18n.t("Colourful button-style text", "Rangeen button jaisa text"), { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.CHANNEL_BRANDING) })
        SourceRow("Lower third (naam)", TgkI18n.t("Name + channel bar at the bottom", "Neeche naam + channel ki patti"), { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.LOWER_THIRD) })
        SourceRow("Scrolling ticker", "Chalta hua text (follow/like)", { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.SCROLLING_TICKER) })
        Text(
            TgkI18n.t("Chat: turn it on with the \"Show chat on video\" switch in the Live tab.", "Chat: Live tab me \"Video par chat dikhao\" switch se aati hai."),
            style = MaterialTheme.typography.labelSmall,
            color = TgkPalette.TextSecondary,
        )
    }
}

@Composable
private fun SourceRow(title: String, subtitle: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, TgkPalette.BorderHairline)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TgkPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary)
        }
        Text("+", color = TgkPalette.NeonCyan)
    }
}

@Composable
private fun LayersPanel(layers: List<OverlayLayerModel>, selectedId: String?, viewModel: LiveStudioViewModel) {
    val small = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Front-most layer first, like Prism's Layers list.
        items(layers.asReversed(), key = { it.id }) { l ->
            val selected = l.id == selectedId
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(TgkPalette.SurfaceSubtle)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { viewModel.selectOverlay(l.id) }, modifier = Modifier.weight(1f)) {
                        Text(
                            (if (l.locked) "[lock] " else "") + l.title,
                            color = if (selected) TgkPalette.NeonCyan else TgkPalette.TextPrimary,
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Switch(checked = l.visible, onCheckedChange = { v -> viewModel.updateOverlay(l.id) { it.copy(visible = v) } })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { viewModel.moveOverlayOrder(l.id, 1) }, contentPadding = small) { Text(TgkI18n.t("Up", "Upar")) }
                    OutlinedButton(onClick = { viewModel.moveOverlayOrder(l.id, -1) }, contentPadding = small) { Text(TgkI18n.t("Down", "Neeche")) }
                    OutlinedButton(onClick = { viewModel.updateOverlay(l.id) { it.copy(locked = !it.locked) } }, contentPadding = small) {
                        Text(if (l.locked) TgkI18n.t("Unlock", "Khol do") else TgkI18n.t("Lock", "Lock karo"))
                    }
                    if (l.mediaType != com.tgk.studio.domain.studio.OverlayMediaType.SCREEN) {
                        OutlinedButton(
                            onClick = { viewModel.removeOverlay(l.id) },
                            contentPadding = small,
                            border = BorderStroke(1.dp, TgkPalette.SignalCritical),
                        ) { Text(TgkI18n.t("Delete", "Hatao"), color = TgkPalette.SignalCritical) }
                    }
                }
                if (selected) {
                    OverlayToolbar(
                        layers = layers,
                        selectedId = selectedId,
                        onAddText = {}, onAddImage = {}, onAddWeb = {},
                        onDuplicate = viewModel::duplicateSelectedOverlay,
                        onFront = { viewModel.moveSelectedOverlayOrder(1) },
                        onBack = { viewModel.moveSelectedOverlayOrder(-1) },
                        onCenter = {
                            viewModel.updateOverlay(l.id) {
                                it.copy(
                                    positionXPercent = (100f - it.widthPercent * it.scale) / 2f,
                                    positionYPercent = (100f - it.heightPercent * it.scale) / 2f,
                                )
                            }
                        },
                        onDelete = { viewModel.removeOverlay(l.id) },
                        onUpdate = viewModel::updateOverlay,
                        onUpdateBoth = viewModel::updateOverlayBothCanvases,
                        showAddButtons = false,
                        onScreenFit = viewModel::fitScreenLayer,
                    )
                }
            }
        }
    }
}

/** Prism-style handles on the selected layer: X (delete) top-right, round handle bottom-right (resize + rotate). */
@Composable
private fun SelectionHandles(
    layer: OverlayLayerModel,
    frameW: Float,
    frameH: Float,
    onDelete: () -> Unit,
    onTransform: (Float, Float, Float, Float) -> Unit,
    onEnd: () -> Unit,
) {
    val bw = frameW * layer.widthPercent * layer.scale / 100f
    val bh = frameH * layer.heightPercent * layer.scale / 100f
    val cx = frameW * layer.positionXPercent / 100f + bw / 2f
    val cy = frameH * layer.positionYPercent / 100f + bh / 2f
    val rad = Math.toRadians(layer.rotationDegrees.toDouble())
    fun corner(sx: Float, sy: Float): Offset {
        val dx = sx * bw / 2f
        val dy = sy * bh / 2f
        return Offset(
            cx + (dx * cos(rad) - dy * sin(rad)).toFloat(),
            cy + (dx * sin(rad) + dy * cos(rad)).toFloat(),
        )
    }
    val del = corner(1f, -1f)
    val grip = corner(1f, 1f)
    val handleSize = 28.dp
    val half = with(LocalDensity.current) { handleSize.toPx() / 2f }

    if (layer.mediaType != com.tgk.studio.domain.studio.OverlayMediaType.SCREEN) {
        Box(
            Modifier
                .offset { IntOffset((del.x - half).toInt(), (del.y - half).toInt()) }
                .size(handleSize)
                .clip(CircleShape)
                .background(Color.White)
                .pointerInput(layer.id) { detectTapOnly(onDelete) },
            contentAlignment = Alignment.Center,
        ) { Text("X", color = Color.Black, fontWeight = FontWeight.Bold) }
    }

    val centerNow by rememberUpdatedState(Offset(cx, cy))
    val gripNow by rememberUpdatedState(grip)
    val onTransformNow by rememberUpdatedState(onTransform)
    Box(
        Modifier
            .offset { IntOffset((grip.x - half).toInt(), (grip.y - half).toInt()) }
            .size(handleSize)
            .clip(CircleShape)
            .background(TgkPalette.NeonCyan)
            .pointerInput(layer.id) {
                var p = Offset.Zero
                detectDragGestures(
                    onDragStart = { p = gripNow },
                    onDragEnd = onEnd,
                    onDragCancel = onEnd,
                ) { change, drag ->
                    change.consume()
                    val c = centerNow
                    val prev = p
                    p += drag
                    val d0 = distance(prev, c)
                    val d1 = distance(p, c)
                    if (d0 > 1f && d1 > 1f) {
                        val a0 = atan2((prev.y - c.y).toDouble(), (prev.x - c.x).toDouble())
                        val a1 = atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())
                        onTransformNow(0f, 0f, d1 / d0, Math.toDegrees(a1 - a0).toFloat())
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text("o", color = Color.Black, fontWeight = FontWeight.Bold) }
}

private fun distance(a: Offset, b: Offset): Float {
    val dx = a.x - b.x
    val dy = a.y - b.y
    return sqrt(dx * dx + dy * dy)
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTapOnly(onTap: () -> Unit) {
    detectTapGestures(onTap = { onTap() })
}
