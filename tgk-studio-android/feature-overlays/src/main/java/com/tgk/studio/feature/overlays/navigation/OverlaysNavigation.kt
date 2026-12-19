package com.tgk.studio.feature.overlays.navigation

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.creator.AnimatedTextStyle
import com.tgk.studio.domain.creator.CompatibilityStatus
import com.tgk.studio.domain.creator.CreatorMediaSourceType
import com.tgk.studio.domain.creator.CreatorOverlayLayer
import com.tgk.studio.domain.creator.CreatorStudioManager
import com.tgk.studio.domain.creator.CreatorStudioState
import com.tgk.studio.domain.creator.EntranceAnimation
import com.tgk.studio.domain.creator.ExitAnimation
import com.tgk.studio.domain.creator.LicensedAssetCatalog
import com.tgk.studio.domain.creator.LoopAnimation
import com.tgk.studio.domain.creator.SourceCompatibilityReport
import com.tgk.studio.domain.studio.OverlayLayerModel
import com.tgk.studio.domain.studio.OverlayMediaType
import com.tgk.studio.domain.studio.OverlayTransitionType
import com.tgk.studio.domain.studio.StudioOverlayService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import javax.inject.Inject
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismToggleSwitch
import com.tgk.studio.core.ui.components.PrismPrimaryButton
import com.tgk.studio.core.ui.components.PrismPillChip

@HiltViewModel
class OverlaysViewModel @Inject constructor(
    private val overlayService: StudioOverlayService,
    private val creatorStudioManager: CreatorStudioManager,
) : ViewModel() {
    val legacyLayers: StateFlow<List<OverlayLayerModel>> = overlayService.layers
    val studioState: StateFlow<CreatorStudioState> = creatorStudioManager.state

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _savedSnapshotJson = MutableStateFlow<String?>(null)
    val savedSnapshotJson: StateFlow<String?> = _savedSnapshotJson.asStateFlow()

    fun addCreatorLayer(
        title: String,
        sourceType: CreatorMediaSourceType,
        textStyle: AnimatedTextStyle?,
        content: String,
        subtext: String,
        assetUri: String?,
        qrPayload: String?,
    ) {
        val nextZ = (studioState.value.layers.maxOfOrNull { it.zIndex } ?: -1) + 1
        val normalizedTitle = title.trim().ifBlank { sourceType.name.replace('_', ' ') }
        val layer = CreatorOverlayLayer(
            id = "ov-${UUID.randomUUID().toString().take(8)}",
            title = normalizedTitle,
            sourceType = sourceType,
            textStyle = if (sourceType == CreatorMediaSourceType.TEXT || sourceType == CreatorMediaSourceType.LOGO) {
                textStyle ?: AnimatedTextStyle.LOWER_THIRD
            } else {
                null
            },
            content = content.trim().ifBlank { normalizedTitle },
            subtext = subtext.trim(),
            assetUri = assetUri?.trim()?.ifBlank { null },
            qrPayload = if (sourceType == CreatorMediaSourceType.QR_CODE) {
                qrPayload?.trim()?.ifBlank { "https://tgkstudio.app/@tgkstudio" }
            } else {
                null
            },
            zIndex = nextZ,
            entranceAnimation = if (sourceType == CreatorMediaSourceType.QR_CODE) {
                EntranceAnimation.ZOOM_POP
            } else {
                EntranceAnimation.FADE_IN
            },
            exitAnimation = ExitAnimation.FADE_OUT,
            loopAnimation = if (textStyle == AnimatedTextStyle.SCROLLING_TICKER) {
                LoopAnimation.SCROLL_MARQUEE
            } else {
                LoopAnimation.NONE
            },
            license = when (sourceType) {
                CreatorMediaSourceType.AUDIO_ASSET -> LicensedAssetCatalog.CC0_AUDIO_STINGER
                CreatorMediaSourceType.PNG,
                CreatorMediaSourceType.JPEG,
                CreatorMediaSourceType.GIF,
                CreatorMediaSourceType.LOCAL_VIDEO,
                CreatorMediaSourceType.VIDEO_PLAYLIST,
                CreatorMediaSourceType.IMAGE_PLAYLIST -> LicensedAssetCatalog.USER_SUPPLIED_MEDIA
                else -> LicensedAssetCatalog.TGK_ORIGINAL_VECTOR
            },
            gifFrameCount = if (sourceType == CreatorMediaSourceType.GIF) 48 else 1,
        )
        creatorStudioManager.addLayer(layer)
        overlayService.addLayer(
            OverlayLayerModel(
                id = layer.id,
                title = layer.title,
                mediaType = when (sourceType) {
                    CreatorMediaSourceType.PNG, CreatorMediaSourceType.JPEG -> OverlayMediaType.IMAGE_PNG
                    CreatorMediaSourceType.GIF -> OverlayMediaType.ANIMATED_GIF
                    CreatorMediaSourceType.LOGO -> OverlayMediaType.LOGO
                    else -> OverlayMediaType.TEXT
                },
                textContent = layer.content,
                assetUri = layer.assetUri,
                transition = OverlayTransitionType.FADE,
            ),
        )
        _statusBanner.value = "Added ${sourceType.name.replace('_', ' ')} layer '${layer.title}'."
    }

    fun toggleVisibility(id: String) = reportResult(creatorStudioManager.updateLayer(id) { it.copy(visible = !it.visible) })
    fun toggleLocked(id: String, currentLocked: Boolean) {
        reportResult(creatorStudioManager.setLayerLocked(id, !currentLocked))
    }

    fun updatePosition(id: String, xPercent: Float, yPercent: Float) =
        reportResult(creatorStudioManager.updateLayer(id) { it.copy(xPercent = xPercent, yPercent = yPercent) })

    fun updateDimensions(id: String, widthPercent: Float, heightPercent: Float) =
        reportResult(creatorStudioManager.updateLayer(id) { it.copy(widthPercent = widthPercent, heightPercent = heightPercent) })

    fun updateOpacity(id: String, opacity: Float) =
        reportResult(creatorStudioManager.updateLayer(id) { it.copy(opacity = opacity) })

    fun updateScale(id: String, scale: Float) =
        reportResult(creatorStudioManager.updateLayer(id) { it.copy(scale = scale) })

    fun updateRotation(id: String, deg: Float) =
        reportResult(creatorStudioManager.updateLayer(id) { it.copy(rotationDegrees = deg) })

    fun cycleEntranceAnimation(id: String) {
        val values = EntranceAnimation.entries
        reportResult(
            creatorStudioManager.updateLayer(id) { layer ->
                val next = values[(values.indexOf(layer.entranceAnimation) + 1) % values.size]
                layer.copy(entranceAnimation = next)
            },
        )
    }

    fun cycleExitAnimation(id: String) {
        val values = ExitAnimation.entries
        reportResult(
            creatorStudioManager.updateLayer(id) { layer ->
                val next = values[(values.indexOf(layer.exitAnimation) + 1) % values.size]
                layer.copy(exitAnimation = next)
            },
        )
    }

    fun moveLayer(id: String, delta: Int) = reportResult(creatorStudioManager.reorderLayer(id, delta))
    fun removeLayer(id: String) = reportResult(creatorStudioManager.removeLayer(id))

    fun compatibilityReports(): List<SourceCompatibilityReport> =
        creatorStudioManager.evaluateAllSourcesCompatibility()

    fun saveLayoutSnapshot() {
        _savedSnapshotJson.value = creatorStudioManager.exportSnapshotJson()
        _statusBanner.value = "Saved Creator Studio overlay & scene snapshot (${studioState.value.layers.size} layers)."
    }

    fun restoreLayoutSnapshot() {
        val snapshot = _savedSnapshotJson.value
        if (snapshot.isNullOrBlank()) {
            _statusBanner.value = "Save a layout snapshot first before restoring."
            return
        }
        when (val res = creatorStudioManager.restoreSnapshotJson(snapshot)) {
            is TgkResult.Success -> _statusBanner.value = "Restored ${res.data.layers.size} layers and ${res.data.scenes.size} scenes."
            is TgkResult.Failure -> _statusBanner.value = res.error.userMessage
        }
    }

    private fun <T> reportResult(result: TgkResult<T>) {
        if (result is TgkResult.Failure) {
            _statusBanner.value = result.error.userMessage
        }
    }
}

fun NavGraphBuilder.overlaysScreen(layoutMode: StudioLayoutMode, onNavigate: (TgkRoute) -> Unit = {}) {
    composable<TgkRoute.Overlays> {
        OverlaysScreen(layoutMode = layoutMode, onNavigate = onNavigate)
    }
}

@Composable
fun OverlaysScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit = {},
    viewModel: OverlaysViewModel = hiltViewModel(),
) {
    val state by viewModel.studioState.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val savedSnapshot by viewModel.savedSnapshotJson.collectAsStateWithLifecycle()
    val compatibilityReports = remember(state.layers, state.permissions) {
        viewModel.compatibilityReports().associateBy { it.layerId }
    }

    var selectedSourceType by remember { mutableStateOf(CreatorMediaSourceType.TEXT) }
    var selectedTextStyle by remember { mutableStateOf(AnimatedTextStyle.LOWER_THIRD) }
    var newTitle by remember { mutableStateOf("") }
    var newContent by remember { mutableStateOf("") }
    var newSubtext by remember { mutableStateOf("") }
    var newUriOrQr by remember { mutableStateOf("") }

    val pad = if (layoutMode == StudioLayoutMode.PHONE_PORTRAIT) 16.dp else 24.dp
    val orderedLayers = remember(state.layers) { state.layers.sortedByDescending { it.zIndex } }
    var showAdd by remember { mutableStateOf(false) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    fun nice(name: String): String = name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .imePadding()
            .padding(horizontal = pad),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = pad, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = TgkI18n.t("Studio", "Studio"),
                style = MaterialTheme.typography.headlineSmall,
                color = TgkPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = TgkI18n.t(
                    "Logos, text, chat and images that appear on your live.",
                    "Logo, text, chat aur images jo aapki live me dikhte hain.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TgkPalette.TextSecondary,
            )
        }

        // The real place to position things: drag, resize and rotate them on the picture.
        item {
            PrismGlassCard(modifier = Modifier.fillMaxWidth(), isHighlighted = true) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        TgkI18n.t("Scene edit", "Scene edit"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TgkPalette.TextPrimary,
                    )
                    Text(
                        TgkI18n.t(
                            "Place every layer with your fingers on the 16:9 and 9:16 picture.",
                            "Har layer ko 16:9 aur 9:16 picture par ungli se jagah do.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )
                    PrismPrimaryButton(
                        text = TgkI18n.t("Open Scene edit", "Scene edit kholo"),
                        onClick = {
                            com.tgk.studio.core.ui.navigation.SceneEditRequest.pending.value = true
                            onNavigate(TgkRoute.LiveStudio)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Compact snapshot bar (memory warning only when it matters)
        item {
            PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                TgkI18n.t("Layout backup", "Layout backup"),
                                style = MaterialTheme.typography.titleSmall,
                                color = TgkPalette.TextPrimary,
                            )
                            Text(
                                "${"%.0f".format(state.memoryPlan.totalOptimizedMb)} / ${state.memoryPlan.budgetMb} MB " + TgkI18n.t("memory used", "memory use"),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.memoryPlan.withinBudget) TgkPalette.TextSecondary else TgkPalette.SignalLive,
                            )
                        }
                        PrismPillChip(label = TgkI18n.t("Save", "Save"), selected = true, onClick = { viewModel.saveLayoutSnapshot() })
                        PrismPillChip(
                            label = TgkI18n.t("Restore", "Wapas lao"),
                            selected = false,
                            onClick = { if (savedSnapshot != null) viewModel.restoreLayoutSnapshot() },
                        )
                    }
                    state.memoryPlan.warning?.let { warning ->
                        Text(warning, style = MaterialTheme.typography.bodySmall, color = TgkPalette.SignalLive)
                    }
                    statusBanner?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                    }
                }
            }
        }

        // Add source (collapsed by default)
        item {
            PrismGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            TgkI18n.t("Add source", "Source jodo"),
                            style = MaterialTheme.typography.titleSmall,
                            color = TgkPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        PrismPillChip(
                            label = if (showAdd) TgkI18n.t("Close", "Band") else "+ " + TgkI18n.t("Add", "Jodo"),
                            selected = !showAdd,
                            onClick = { showAdd = !showAdd },
                        )
                    }
                    if (showAdd) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(CreatorMediaSourceType.entries) { srcType ->
                                PrismPillChip(
                                    label = nice(srcType.name),
                                    selected = selectedSourceType == srcType,
                                    onClick = { selectedSourceType = srcType },
                                )
                            }
                        }
                        val isTextual = selectedSourceType == CreatorMediaSourceType.TEXT || selectedSourceType == CreatorMediaSourceType.LOGO
                        if (isTextual) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AnimatedTextStyle.entries) { style ->
                                    PrismPillChip(
                                        label = nice(style.name),
                                        selected = selectedTextStyle == style,
                                        onClick = { selectedTextStyle = style },
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            label = { Text(TgkI18n.t("Name", "Naam")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (isTextual) {
                            OutlinedTextField(
                                value = newContent,
                                onValueChange = { newContent = it },
                                label = { Text(TgkI18n.t("Text", "Text")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = newSubtext,
                                onValueChange = { newSubtext = it },
                                label = { Text(TgkI18n.t("Small text / handle (optional)", "Chhota text / handle (optional)")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            OutlinedTextField(
                                value = newUriOrQr,
                                onValueChange = { newUriOrQr = it },
                                label = {
                                    Text(
                                        when (selectedSourceType) {
                                            CreatorMediaSourceType.QR_CODE -> "QR link (URL)"
                                            CreatorMediaSourceType.WEB_WIDGET -> "HTTPS widget link"
                                            CreatorMediaSourceType.EXTERNAL_RTMP -> "rtmp:// or rtmps:// link"
                                            else -> TgkI18n.t("File path / content:// link", "File path / content:// link")
                                        },
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        PrismPrimaryButton(
                            text = "+ " + TgkI18n.t("Add ${nice(selectedSourceType.name)}", "${nice(selectedSourceType.name)} jodo"),
                            onClick = {
                                viewModel.addCreatorLayer(
                                    title = newTitle,
                                    sourceType = selectedSourceType,
                                    textStyle = selectedTextStyle,
                                    content = newContent,
                                    subtext = newSubtext,
                                    assetUri = if (selectedSourceType == CreatorMediaSourceType.QR_CODE) null else newUriOrQr,
                                    qrPayload = if (selectedSourceType == CreatorMediaSourceType.QR_CODE) newUriOrQr else null,
                                )
                                newTitle = ""
                                newContent = ""
                                newSubtext = ""
                                newUriOrQr = ""
                                showAdd = false
                            },
                        )
                    }
                }
            }
        }

        item {
            Text(
                TgkI18n.t("Layers (top = in front)", "Layers (upar wali aage dikhti hai)"),
                style = MaterialTheme.typography.titleSmall,
                color = TgkPalette.TextSecondary,
            )
        }

        items(orderedLayers, key = { it.id }) { layer ->
            val compat = compatibilityReports[layer.id]
            val expanded = expandedId == layer.id
            PrismGlassCard(modifier = Modifier.fillMaxWidth(), isHighlighted = layer.visible && !layer.locked) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = layer.title + if (layer.locked) "  🔒" else "",
                                style = MaterialTheme.typography.titleSmall,
                                color = TgkPalette.TextPrimary,
                                maxLines = 1,
                            )
                            Text(
                                text = nice(layer.sourceType.name) + (layer.textStyle?.let { " · " + nice(it.name) } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.TextSecondary,
                            )
                            compat?.takeIf {
                                it.status == CompatibilityStatus.UNSUPPORTED || it.status == CompatibilityStatus.PERMISSION_REQUIRED
                            }?.let { report ->
                                Text(
                                    text = report.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TgkPalette.SignalLive,
                                )
                            }
                        }
                        PrismPillChip(
                            label = if (expanded) TgkI18n.t("Done", "Ho gaya") else TgkI18n.t("Adjust", "Adjust"),
                            selected = expanded,
                            onClick = { expandedId = if (expanded) null else layer.id },
                        )
                        PrismToggleSwitch(
                            checked = layer.visible,
                            onCheckedChange = { if (!layer.locked) viewModel.toggleVisibility(layer.id) },
                        )
                    }

                    if (expanded) {
                        @Composable
                        fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary)
                            Slider(value = value, enabled = !layer.locked, onValueChange = onChange, valueRange = range)
                        }
                        LabeledSlider(TgkI18n.t("Left / right", "Left / right") + " ${layer.xPercent.toInt()}%", layer.xPercent, 0f..95f) {
                            viewModel.updatePosition(layer.id, it, layer.yPercent)
                        }
                        LabeledSlider(TgkI18n.t("Up / down", "Upar / neeche") + " ${layer.yPercent.toInt()}%", layer.yPercent, 0f..95f) {
                            viewModel.updatePosition(layer.id, layer.xPercent, it)
                        }
                        LabeledSlider(TgkI18n.t("Size", "Size") + " ${(layer.scale * 100).toInt()}%", layer.scale, 0.25f..2.5f) {
                            viewModel.updateScale(layer.id, it)
                        }
                        LabeledSlider(TgkI18n.t("Opacity", "Opacity") + " ${(layer.opacity * 100).toInt()}%", layer.opacity, 0f..1f) {
                            viewModel.updateOpacity(layer.id, it)
                        }
                        LabeledSlider(TgkI18n.t("Rotate", "Ghumao") + " ${layer.rotationDegrees.toInt()}°", layer.rotationDegrees, -180f..180f) {
                            viewModel.updateRotation(layer.id, it)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                PrismPillChip(
                                    label = if (layer.locked) TgkI18n.t("Unlock", "Unlock") else TgkI18n.t("Lock", "Lock"),
                                    selected = layer.locked,
                                    onClick = { viewModel.toggleLocked(layer.id, layer.locked) },
                                )
                            }
                            item {
                                PrismPillChip(
                                    label = TgkI18n.t("Bring forward", "Aage lao"),
                                    selected = false,
                                    onClick = { if (!layer.locked) viewModel.moveLayer(layer.id, 1) },
                                )
                            }
                            item {
                                PrismPillChip(
                                    label = TgkI18n.t("Send back", "Peeche bhejo"),
                                    selected = false,
                                    onClick = { if (!layer.locked) viewModel.moveLayer(layer.id, -1) },
                                )
                            }
                            item {
                                PrismPillChip(
                                    label = "In: " + nice(layer.entranceAnimation.name),
                                    selected = false,
                                    onClick = { if (!layer.locked) viewModel.cycleEntranceAnimation(layer.id) },
                                )
                            }
                            item {
                                PrismPillChip(
                                    label = "Out: " + nice(layer.exitAnimation.name),
                                    selected = false,
                                    onClick = { if (!layer.locked) viewModel.cycleExitAnimation(layer.id) },
                                )
                            }
                            item {
                                PrismPillChip(
                                    label = TgkI18n.t("Remove", "Hatao"),
                                    selected = false,
                                    onClick = { if (!layer.locked) viewModel.removeLayer(layer.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
