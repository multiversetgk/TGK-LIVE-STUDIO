package com.tgk.studio.feature.overlays.navigation

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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

fun NavGraphBuilder.overlaysScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Overlays> {
        OverlaysScreen(layoutMode = layoutMode)
    }
}

@Composable
fun OverlaysScreen(
    layoutMode: StudioLayoutMode,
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TgkPalette.Background)
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Creator Studio · Multi-Layer Overlay Editor",
                style = MaterialTheme.typography.titleLarge,
                color = TgkPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "12 media sources (PNG, JPEG, GIF, local video, animated text, QR, logo, audio, playlists, HTTPS widgets, RTMP), locking, memory optimization, and JSON save/restore.",
                style = MaterialTheme.typography.bodySmall,
                color = TgkPalette.TextSecondary,
            )
        }

        // Memory Optimizer + Save/Restore Bar
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, if (state.memoryPlan.withinBudget) TgkPalette.NeonCyan else TgkPalette.SignalLive),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "GPU Memory Optimizer: ${"%.1f".format(state.memoryPlan.totalOptimizedMb)} / ${state.memoryPlan.budgetMb} MB (raw ${"%.1f".format(state.memoryPlan.totalRawMb)} MB)",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (state.memoryPlan.withinBudget) TgkPalette.NeonCyan else TgkPalette.SignalLive,
                    )
                    state.memoryPlan.warning?.let { warning ->
                        Text(warning, style = MaterialTheme.typography.bodySmall, color = TgkPalette.SignalLive)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.saveLayoutSnapshot() },
                            colors = ButtonDefaults.buttonColors(containerColor = TgkPalette.ElectricBlue),
                        ) { Text(TgkI18n.t("Save Snapshot", "Snapshot save karo")) }
                        OutlinedButton(
                            onClick = { viewModel.restoreLayoutSnapshot() },
                            enabled = savedSnapshot != null,
                        ) { Text(TgkI18n.t("Restore Snapshot", "Snapshot wapas lao"), color = TgkPalette.NeonCyan) }
                    }
                    statusBanner?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = TgkPalette.AccentPurple)
                    }
                }
            }
        }

        // Add Any of the 12 Media Sources + 6 Animated Text Styles
        item {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add Media Source (12 Types)", style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(CreatorMediaSourceType.entries) { srcType ->
                            FilterChip(
                                selected = selectedSourceType == srcType,
                                onClick = { selectedSourceType = srcType },
                                label = { Text(srcType.name.replace('_', ' ')) },
                            )
                        }
                    }

                    if (selectedSourceType == CreatorMediaSourceType.TEXT || selectedSourceType == CreatorMediaSourceType.LOGO) {
                        Text("Animated Text Role", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextSecondary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AnimatedTextStyle.entries) { style ->
                                FilterChip(
                                    selected = selectedTextStyle == style,
                                    onClick = { selectedTextStyle = style },
                                    label = { Text(style.name.replace('_', ' ')) },
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text(TgkI18n.t("Layer Title", "Layer ka title")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newContent,
                        onValueChange = { newContent = it },
                        label = { Text(TgkI18n.t("Headline / Text / Media Label", "Headline / Text / Media label")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newSubtext,
                        onValueChange = { newSubtext = it },
                        label = { Text(TgkI18n.t("Subtext / Handle", "Subtext / Handle")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (selectedSourceType != CreatorMediaSourceType.TEXT && selectedSourceType != CreatorMediaSourceType.LOGO) {
                        OutlinedTextField(
                            value = newUriOrQr,
                            onValueChange = { newUriOrQr = it },
                            label = {
                                Text(
                                    when (selectedSourceType) {
                                        CreatorMediaSourceType.QR_CODE -> "QR Payload URL"
                                        CreatorMediaSourceType.WEB_WIDGET -> "Allowlisted HTTPS Widget URL"
                                        CreatorMediaSourceType.EXTERNAL_RTMP -> "External rtmp:// or rtmps:// URL"
                                        else -> "Local content:// URI or Asset Path"
                                    },
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Button(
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
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TgkPalette.NeonCyan, contentColor = TgkPalette.OnNeonCyan),
                    ) {
                        Text("+ Add ${selectedSourceType.name.replace('_', ' ')} Layer")
                    }
                }
            }
        }

        // Editable Layer Cards
        items(orderedLayers, key = { it.id }) { layer ->
            val compat = compatibilityReports[layer.id]
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(
                    1.dp,
                    when {
                        layer.locked -> TgkPalette.AccentPurple
                        layer.visible -> TgkPalette.NeonCyan
                        else -> TgkPalette.BorderHairline
                    },
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Z${layer.zIndex} · ${layer.title}${if (layer.locked) " [LOCKED]" else ""}",
                                style = MaterialTheme.typography.titleSmall,
                                color = TgkPalette.TextPrimary,
                            )
                            Text(
                                text = "${layer.sourceType.name} · ${layer.textStyle?.name ?: "MEDIA"} · License: ${layer.license.licenseId}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TgkPalette.NeonCyan,
                            )
                            compat?.let { report ->
                                Text(
                                    text = "${report.status.name}: ${report.detail}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (report.status == CompatibilityStatus.UNSUPPORTED || report.status == CompatibilityStatus.PERMISSION_REQUIRED) {
                                        TgkPalette.SignalLive
                                    } else {
                                        TgkPalette.TextSecondary
                                    },
                                )
                            }
                        }
                        Switch(
                            checked = layer.visible,
                            enabled = !layer.locked,
                            onCheckedChange = { viewModel.toggleVisibility(layer.id) },
                        )
                    }

                    Text(
                        text = "Pos (${layer.xPercent.toInt()}%, ${layer.yPercent.toInt()}%) · Size ${layer.widthPercent.toInt()}%×${layer.heightPercent.toInt()}% · Scale ${(layer.scale * 100).toInt()}% · Rot ${layer.rotationDegrees.toInt()}° · Opacity ${(layer.opacity * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )

                    Slider(
                        value = layer.xPercent,
                        enabled = !layer.locked,
                        onValueChange = { viewModel.updatePosition(layer.id, it, layer.yPercent) },
                        valueRange = 0f..95f,
                    )
                    Slider(
                        value = layer.yPercent,
                        enabled = !layer.locked,
                        onValueChange = { viewModel.updatePosition(layer.id, layer.xPercent, it) },
                        valueRange = 0f..95f,
                    )
                    Slider(
                        value = layer.widthPercent,
                        enabled = !layer.locked,
                        onValueChange = { viewModel.updateDimensions(layer.id, it, layer.heightPercent) },
                        valueRange = 5f..100f,
                    )
                    Slider(
                        value = layer.heightPercent,
                        enabled = !layer.locked,
                        onValueChange = { viewModel.updateDimensions(layer.id, layer.widthPercent, it) },
                        valueRange = 5f..100f,
                    )
                    Slider(
                        value = layer.opacity,
                        enabled = !layer.locked,
                        onValueChange = { viewModel.updateOpacity(layer.id, it) },
                        valueRange = 0f..1f,
                    )
                    Slider(
                        value = layer.scale,
                        enabled = !layer.locked,
                        onValueChange = { viewModel.updateScale(layer.id, it) },
                        valueRange = 0.25f..2.5f,
                    )
                    Slider(
                        value = layer.rotationDegrees,
                        enabled = !layer.locked,
                        onValueChange = { viewModel.updateRotation(layer.id, it) },
                        valueRange = -180f..180f,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { viewModel.toggleLocked(layer.id, layer.locked) }) {
                            Text(if (layer.locked) "Unlock" else "Lock", color = TgkPalette.AccentPurple)
                        }
                        OutlinedButton(enabled = !layer.locked, onClick = { viewModel.cycleEntranceAnimation(layer.id) }) {
                            Text("In: ${layer.entranceAnimation.name}", color = TgkPalette.NeonCyan)
                        }
                        OutlinedButton(enabled = !layer.locked, onClick = { viewModel.cycleExitAnimation(layer.id) }) {
                            Text("Out: ${layer.exitAnimation.name}", color = TgkPalette.TextPrimary)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !layer.locked, onClick = { viewModel.moveLayer(layer.id, 1) }) {
                            Text(TgkI18n.t("Layer Up", "Layer upar"), color = TgkPalette.NeonCyan)
                        }
                        OutlinedButton(enabled = !layer.locked, onClick = { viewModel.moveLayer(layer.id, -1) }) {
                            Text(TgkI18n.t("Layer Down", "Layer neeche"), color = TgkPalette.TextPrimary)
                        }
                        OutlinedButton(enabled = !layer.locked, onClick = { viewModel.removeLayer(layer.id) }) {
                            Text(TgkI18n.t("Remove", "Hatao"), color = TgkPalette.TextSecondary)
                        }
                    }
                }
            }
        }
    }
}
