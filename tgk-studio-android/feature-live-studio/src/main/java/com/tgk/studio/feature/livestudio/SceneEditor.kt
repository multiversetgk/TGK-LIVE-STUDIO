package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Star
import androidx.compose.ui.graphics.vector.ImageVector
import com.tgk.studio.core.ui.components.PrismPillChip
import com.tgk.studio.core.ui.theme.Prism
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.key
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentSize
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

    // 9:16-only live: open straight on the 9:16 canvas (like Prism), not on 16:9.
    val liveForm by viewModel.liveForm.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (liveForm.portraitOnly) viewModel.setEditingCanvas(com.tgk.studio.domain.studio.OverlayCanvas.PORTRAIT)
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
            val canUndo by viewModel.canUndoOverlay.collectAsStateWithLifecycle()
            val canRedo by viewModel.canRedoOverlay.collectAsStateWithLifecycle()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onClose) { Text(TgkI18n.t("< Done", "< Ho gaya"), color = Prism.NeonLime, fontWeight = FontWeight.SemiBold) }
                Text(TgkI18n.t("Scene edit", "Scene edit"), style = MaterialTheme.typography.titleMedium, color = Prism.TextPrimary, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = viewModel::copyLayoutToOtherCanvas) {
                    Text(if (portrait) TgkI18n.t("Copy > 16:9", "16:9 me copy") else TgkI18n.t("Copy > 9:16", "9:16 me copy"), color = Prism.NeonLime)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrismPillChip(label = "16:9", selected = !portrait, onClick = { viewModel.setEditingCanvas(com.tgk.studio.domain.studio.OverlayCanvas.LANDSCAPE) })
                PrismPillChip(label = "9:16", selected = portrait, onClick = { viewModel.setEditingCanvas(com.tgk.studio.domain.studio.OverlayCanvas.PORTRAIT) })
                Spacer(Modifier.weight(1f))
                TextButton(onClick = viewModel::undoOverlay, enabled = canUndo) {
                    Text(TgkI18n.t("Undo", "Wapas"), color = if (canUndo) Prism.TextPrimary else Prism.TextSecondary.copy(alpha = 0.4f))
                }
                TextButton(onClick = viewModel::redoOverlay, enabled = canRedo) {
                    Text(TgkI18n.t("Redo", "Aage"), color = if (canRedo) Prism.TextPrimary else Prism.TextSecondary.copy(alpha = 0.4f))
                }
            }

            val blurBg by viewModel.blurBgEnabled.collectAsStateWithLifecycle()
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(TgkI18n.t("Game screen:", "Game screen:"), style = MaterialTheme.typography.labelMedium, color = Prism.TextSecondary)
                PrismPillChip(label = TgkI18n.t("Landscape", "Landscape"), selected = !state.controls.gamePortrait, onClick = { viewModel.setGameOrientation(false) })
                PrismPillChip(label = TgkI18n.t("Portrait", "Portrait"), selected = state.controls.gamePortrait, onClick = { viewModel.setGameOrientation(true) })
                if (portrait) {
                    PrismPillChip(
                        label = if (blurBg) TgkI18n.t("Blur BG ON", "Blur BG ON") else TgkI18n.t("Blur BG OFF", "Blur BG OFF"),
                        selected = blurBg,
                        onClick = { viewModel.setBlurBg(!blurBg) },
                    )
                }
            }

            // ---- Canvas ----
            BoxWithConstraints(
                modifier = Modifier
                    .then(if (portrait) Modifier.fillMaxHeight(0.52f).align(Alignment.CenterHorizontally) else Modifier.fillMaxWidth())
                    .aspectRatio(if (portrait) 9f / 16f else 16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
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
                // Before Live starts there is no compositor, so show hosted web URL widgets as live pages (under the handles).
                if (!state.isMasterRunning) {
                    visible.filter { it.mediaType == OverlayMediaType.WEB && isValidOverlayUrl(it.webSource) }.forEach { l ->
                        key(l.id) { WebLayerPreview(l, wPx, hPx) }
                    }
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
                // Faint banner safe-zone guides for 9:16 Short Live (29% top, 71% bottom; editor-only, never in stream).
                if (portrait) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        val guideColor = Color(0x66E2FF00)
                        listOf(0.29f, 0.71f).forEach { frac ->
                            val y = size.height * frac
                            drawLine(
                                color = guideColor,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.5f,
                                pathEffect = dash,
                            )
                        }
                    }
                }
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
                TgkI18n.t("Drag = move · corner = resize + rotate", "Drag = hilao · kona = bada/chhota + ghumao"),
                style = MaterialTheme.typography.labelSmall,
                color = Prism.TextSecondary,
            )
            if (portrait) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(TgkI18n.t("9:16:", "9:16:"), style = MaterialTheme.typography.labelSmall, color = Prism.TextSecondary)
                    PrismPillChip(label = TgkI18n.t("TGK Retro Short", "TGK Retro Short"), selected = false, onClick = { viewModel.applyShortTemplateRetro() })
                    PrismPillChip(label = TgkI18n.t("Clean Full Game", "Clean Full Game"), selected = false, onClick = { viewModel.applyShortTemplateCleanFit() })
                    PrismPillChip(label = TgkI18n.t("Full 9:16 Fill", "Full 9:16 Fill"), selected = false, onClick = { viewModel.applyShortTemplateFullFill() })
                }
            }

            // ---- Panels ----
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrismPillChip(label = TgkI18n.t("Layers (${layers.size})", "Layers (${layers.size})"), selected = tab == EditorTab.LAYERS, onClick = { tab = EditorTab.LAYERS })
                PrismPillChip(label = TgkI18n.t("+ Add source", "+ Source jodo"), selected = tab == EditorTab.ADD, onClick = { tab = EditorTab.ADD })
            }
            when (tab) {
                EditorTab.ADD -> AddSourcePanel(
                    modifier = Modifier.weight(1f),
                    onText = { viewModel.addTextOverlay(TgkI18n.t("My text", "Mera text")); tab = EditorTab.LAYERS },
                    onWeb = { showWebDialog = true },
                    onImage = { onPickImage(); tab = EditorTab.LAYERS },
                    onLogo = { viewModel.addBrandLogo(); tab = EditorTab.LAYERS },
                    onFacecam = { viewModel.setFacecam(true); tab = EditorTab.LAYERS },
                    onChat = { viewModel.setChatOnVideo(true); tab = EditorTab.LAYERS },
                    onTemplate = { viewModel.addOverlayTemplate(it); tab = EditorTab.LAYERS },
                    onShortRetro = { viewModel.applyShortTemplateRetro(); tab = EditorTab.LAYERS },
                    onShortClean = { viewModel.applyShortTemplateCleanFit(); tab = EditorTab.LAYERS },
                    onShortFill = { viewModel.applyShortTemplateFullFill(); tab = EditorTab.LAYERS },
                )
                EditorTab.LAYERS -> LayersPanel(
                    modifier = Modifier.weight(1f),
                    layers = layers,
                    selectedId = selectedId,
                    viewModel = viewModel,
                    gamePortrait = state.controls.gamePortrait,
                    portraitCanvas = portrait,
                )
            }
        }
    }
}

@Composable
private fun AddSourcePanel(
    modifier: Modifier = Modifier,
    onText: () -> Unit,
    onWeb: () -> Unit,
    onImage: () -> Unit,
    onLogo: () -> Unit,
    onFacecam: () -> Unit,
    onChat: () -> Unit,
    onTemplate: (com.tgk.studio.domain.creator.AnimatedTextStyle) -> Unit,
    onShortRetro: () -> Unit,
    onShortClean: () -> Unit,
    onShortFill: () -> Unit,
) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceTile(TgkI18n.t("Text", "Text"), Icons.Outlined.TextFields, onText, Modifier.weight(1f))
            SourceTile("Web", Icons.Outlined.Language, onWeb, Modifier.weight(1f))
            SourceTile(TgkI18n.t("Image", "Image"), Icons.Outlined.Image, onImage, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceTile("TGK Logo", Icons.Outlined.Star, onLogo, Modifier.weight(1f))
            SourceTile("Facecam", Icons.Outlined.Videocam, onFacecam, Modifier.weight(1f))
            SourceTile(TgkI18n.t("Live chat", "Live chat"), Icons.Outlined.ChatBubbleOutline, onChat, Modifier.weight(1f))
        }
        Text(TgkI18n.t("1-tap 9:16 Short Live templates", "1-tap 9:16 Short Live templates"), style = MaterialTheme.typography.labelMedium, color = Prism.TextSecondary)
        SourceRow(TgkI18n.t("TGK Retro Short", "TGK Retro Short"), TgkI18n.t("Big centered game (42%) + Blur BG, banner space top/bottom", "Bada game (42%) + Blur BG, upar/neeche banner ki jagah"), onShortRetro)
        SourceRow(TgkI18n.t("Clean Full Game", "Clean Full Game"), TgkI18n.t("Full uncropped game + soft Blur BG", "Pura game bina crop + soft Blur BG"), onShortClean)
        SourceRow(TgkI18n.t("Full 9:16 Fill", "Full 9:16 Fill"), TgkI18n.t("Crop game to fill the whole 9:16 screen", "Puri 9:16 screen me game fill karo"), onShortFill)
        Text(TgkI18n.t("Ready templates (both canvases)", "Ready templates (dono canvas me)"), style = MaterialTheme.typography.labelMedium, color = Prism.TextSecondary)
        SourceRow("Playing: game badge", TgkI18n.t("Which game you are playing", "Aap kaunsa game khel rahe ho")) { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.STREAM_TITLE) }
        SourceRow("LIVE badge", TgkI18n.t("Red LIVE tag that blinks", "Laal LIVE tag, blink karta hai")) { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.LIVE_ANNOUNCEMENT) }
        SourceRow("Subscribe / Follow", TgkI18n.t("Colourful button-style text", "Rangeen button jaisa text")) { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.CHANNEL_BRANDING) }
        SourceRow("Lower third", TgkI18n.t("Name + channel bar at the bottom", "Neeche naam + channel ki patti")) { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.LOWER_THIRD) }
        SourceRow("Scrolling ticker", TgkI18n.t("Moving text (follow / like)", "Chalta hua text (follow / like)")) { onTemplate(com.tgk.studio.domain.creator.AnimatedTextStyle.SCROLLING_TICKER) }
    }
}

@Composable
private fun SourceTile(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(Prism.GraphiteCard)
            .border(1.dp, Prism.HairlineBorder, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = Prism.NeonLime, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Prism.TextPrimary, maxLines = 1)
    }
}

@Composable
private fun SourceRow(title: String, subtitle: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Prism.GraphiteCard)
            .border(1.dp, Prism.HairlineBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Prism.TextPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Prism.TextSecondary)
        }
        Text("+", color = Prism.NeonLime, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun LayersPanel(modifier: Modifier = Modifier, layers: List<OverlayLayerModel>, selectedId: String?, viewModel: LiveStudioViewModel, gamePortrait: Boolean, portraitCanvas: Boolean) {
    var renaming by remember { mutableStateOf<OverlayLayerModel?>(null) }
    renaming?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(TgkI18n.t("Rename layer", "Layer ka naam badlo")) },
            text = { OutlinedTextField(value = text, onValueChange = { text = it.take(42) }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val name = text.trim()
                    if (name.isNotEmpty()) viewModel.updateOverlay(target.id) { it.copy(title = name) }
                    renaming = null
                }) { Text(TgkI18n.t("Save", "Save karo")) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(TgkI18n.t("Cancel", "Nahi")) } },
        )
    }
    LazyColumn(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                TgkI18n.t(
                    "Top of the list = in front. Use ⋮ to move a layer forward or back.",
                    "List me sabse upar = sabse aage. ⋮ se layer aage ya peeche karo.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TgkPalette.TextSecondary,
            )
        }
        // Front-most layer first, like Prism's Layers list.
        val order = layers.asReversed()
        items(order, key = { it.id }) { l ->
            val selected = l.id == selectedId
            val isScreen = l.mediaType == OverlayMediaType.SCREEN
            var menu by remember { mutableStateOf(false) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Prism.GraphiteCard)
                    .border(1.dp, if (selected) Prism.NeonLime else Prism.HairlineBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().clickable { viewModel.selectOverlay(l.id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        layerIcon(l.mediaType), null,
                        tint = if (selected) Prism.NeonLime else Prism.TextSecondary,
                        modifier = Modifier.padding(start = 8.dp).size(20.dp),
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(
                            l.title,
                            color = if (selected) Prism.NeonLime else Prism.TextPrimary,
                            maxLines = 1, fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            layerTypeName(l.mediaType),
                            style = MaterialTheme.typography.labelSmall,
                            color = TgkPalette.TextSecondary,
                        )
                    }
                    IconButton(onClick = { viewModel.updateOverlay(l.id) { it.copy(visible = !it.visible) } }) {
                        Icon(
                            if (l.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            TgkI18n.t("Show / hide", "Dikhao / chhupao"),
                            tint = if (l.visible) TgkPalette.TextPrimary else TgkPalette.TextSecondary,
                        )
                    }
                    IconButton(onClick = { viewModel.updateOverlay(l.id) { it.copy(locked = !it.locked) } }) {
                        Icon(
                            if (l.locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                            TgkI18n.t("Lock", "Lock"),
                            tint = if (l.locked) TgkPalette.NeonCyan else TgkPalette.TextSecondary,
                        )
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Outlined.MoreVert, TgkI18n.t("More", "Aur"), tint = TgkPalette.TextSecondary)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(TgkI18n.t("Bring forward", "Upar lao")) },
                                onClick = { menu = false; viewModel.moveOverlayOrder(l.id, 1) },
                            )
                            DropdownMenuItem(
                                text = { Text(TgkI18n.t("Send back", "Neeche bhejo")) },
                                onClick = { menu = false; viewModel.moveOverlayOrder(l.id, -1) },
                            )
                            if (!isScreen) {
                                DropdownMenuItem(
                                    text = { Text(TgkI18n.t("Rename", "Naam badlo")) },
                                    onClick = { menu = false; renaming = l },
                                )
                                DropdownMenuItem(
                                    text = { Text(TgkI18n.t("Duplicate", "Copy banao")) },
                                    onClick = { menu = false; viewModel.selectOverlay(l.id); viewModel.duplicateSelectedOverlay() },
                                )
                                DropdownMenuItem(
                                    text = { Text(TgkI18n.t("Delete", "Hatao"), color = TgkPalette.SignalCritical) },
                                    onClick = { menu = false; viewModel.removeOverlay(l.id) },
                                )
                            }
                        }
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
                        onScreenShortBig = viewModel::fitScreenShortBig,
                        portraitCanvas = portraitCanvas,
                        showLandscapeHint = gamePortrait && !portraitCanvas,
                        onGameLandscape = { viewModel.setGameOrientation(false) },
                    )
                }
            }
        }
    }
}

private fun layerIcon(type: OverlayMediaType) = when (type) {
    OverlayMediaType.TEXT -> Icons.Outlined.TextFields
    OverlayMediaType.WEB -> Icons.Outlined.Language
    OverlayMediaType.FACECAM -> Icons.Outlined.Videocam
    OverlayMediaType.SCREEN -> Icons.Outlined.ScreenShare
    else -> Icons.Outlined.Image
}

private fun layerTypeName(type: OverlayMediaType) = when (type) {
    OverlayMediaType.TEXT -> TgkI18n.t("Text", "Text")
    OverlayMediaType.LOGO -> TgkI18n.t("Logo", "Logo")
    OverlayMediaType.IMAGE_PNG -> TgkI18n.t("Image", "Image")
    OverlayMediaType.ANIMATED_GIF -> "GIF"
    OverlayMediaType.WEB -> "Web"
    OverlayMediaType.FACECAM -> "Facecam"
    OverlayMediaType.SCREEN -> TgkI18n.t("Game screen", "Game screen")
    else -> TgkI18n.t("Overlay", "Overlay")
}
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

/** The real HTML/URL widget drawn in the editor (the stream itself uses a ~1 fps snapshot of the same page). */
@Composable
private fun WebLayerPreview(l: OverlayLayerModel, frameW: Float, frameH: Float) {
    val density = LocalDensity.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val bw = (frameW * l.widthPercent * l.scale / 100f).coerceAtLeast(8f)
    val bh = (frameH * l.heightPercent * l.scale / 100f).coerceAtLeast(8f)
    val x = frameW * l.positionXPercent / 100f
    val y = frameH * l.positionYPercent / 100f
    // The page sees a 640 css px wide viewport, like the stream renderer, then it is scaled into the layer box.
    val cssW = 640f
    val cssH = (cssW * bh / bw).coerceIn(48f, 1080f)
    val scale = bw / (cssW * density.density)
    val webView = remember {
        @Suppress("SetJavaScriptEnabled")
        // Preview only: never takes touches, so dragging the canvas or scrolling the page is not blocked by the WebView.
        object : android.webkit.WebView(context) {
            override fun onTouchEvent(event: android.view.MotionEvent?): Boolean = false
            override fun dispatchTouchEvent(event: android.view.MotionEvent?): Boolean = false
        }.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            settings.mediaPlaybackRequiresUserGesture = false
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isClickable = false
            isFocusable = false
            // Tell the layer panel what happened to the page (loaded / network error / JS error), so a blank widget can be traced.
            val layerId = l.id
            webViewClient = object : android.webkit.WebViewClient() {
                override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                    if (WebPreviewStatus.map[layerId].let { it == null || it.startsWith("Loading") }) {
                        WebPreviewStatus.map[layerId] = TgkI18n.t("Page loaded. If it looks empty, the page itself draws nothing here.", "Page load ho gaya. Khali dikhe to page khud yahan kuch draw nahi kar raha.")
                    }
                }

                override fun onReceivedError(view: android.webkit.WebView?, request: android.webkit.WebResourceRequest?, error: android.webkit.WebResourceError?) {
                    if (request?.isForMainFrame == true) WebPreviewStatus.map[layerId] = TgkI18n.t("Page error: ${error?.description}", "Page error: ${error?.description}")
                }

                override fun onReceivedHttpError(view: android.webkit.WebView?, request: android.webkit.WebResourceRequest?, errorResponse: android.webkit.WebResourceResponse?) {
                    if (request?.isForMainFrame == true) WebPreviewStatus.map[layerId] = "HTTP ${errorResponse?.statusCode} " + TgkI18n.t("from the page address.", "page ke address se.")
                }
            }
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onConsoleMessage(m: android.webkit.ConsoleMessage?): Boolean {
                    if (m?.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                        WebPreviewStatus.map[layerId] = "JS error: ${m.message().take(120)} (line ${m.lineNumber()})"
                    }
                    return true
                }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { webView.destroy() }; WebPreviewStatus.map.remove(l.id) } }
    Box(
        Modifier
            .offset { IntOffset(x.toInt(), y.toInt()) }
            .size(with(density) { bw.toDp() }, with(density) { bh.toDp() })
            .graphicsLayer { rotationZ = l.rotationDegrees; alpha = l.opacity }
            .clipToBounds(),
    ) {
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)) {
            AndroidView(
                factory = { webView },
                update = { v ->
                    val src = l.webSource.trim()
                    if (v.tag != src) {
                        v.tag = src
                        if (isValidOverlayUrl(src)) {
                            WebPreviewStatus.map[l.id] = TgkI18n.t("Loading page…", "Loading page…")
                            v.loadUrl(src)
                        } else {
                            WebPreviewStatus.map[l.id] = TgkI18n.t("Only https:// links are supported.", "Sirf https:// link chalta hai.")
                            v.loadUrl("about:blank")
                        }
                    }
                },
                modifier = Modifier
                    .size(cssW.dp, cssH.dp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }
    }
}


/** Last known state of each web layer's editor preview (layer id -> text), shown under its URL field. */
internal object WebPreviewStatus {
    val map = androidx.compose.runtime.mutableStateMapOf<String, String>()
}
