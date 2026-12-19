package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.i18n.TgkI18n
import androidx.compose.material3.SliderDefaults
import com.tgk.studio.core.ui.theme.Prism
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.tgk.studio.core.ui.theme.TgkPalette
import com.tgk.studio.domain.multioutput.ScenePreviewController
import com.tgk.studio.domain.studio.OverlayLayerModel

/** SurfaceView that shows the real composed scene (camera/screen + overlays) once capture is running. */
@Composable
fun ScenePreviewSurface(
    previewId: String,
    controller: ScenePreviewController,
    sceneRunning: Boolean,
    modifier: Modifier = Modifier,
) {
    var holderRef by remember { mutableStateOf<SurfaceHolder?>(null) }
    var width by remember { mutableStateOf(0) }
    var height by remember { mutableStateOf(0) }

    AndroidView(
        factory = { ctx ->
            SurfaceView(ctx).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(h: SurfaceHolder) { holderRef = h }
                    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hh: Int) {
                        holderRef = h; width = w; height = hh
                    }
                    override fun surfaceDestroyed(h: SurfaceHolder) {
                        controller.detach(previewId)
                        holderRef = null
                    }
                })
            }
        },
        modifier = modifier,
    )

    LaunchedEffect(holderRef, width, height, sceneRunning) {
        val h = holderRef
        if (h != null && width > 0 && height > 0 && sceneRunning) {
            controller.attach(previewId, h.surface, width, height)
        } else {
            controller.detach(previewId)
        }
    }
    DisposableEffect(previewId) { onDispose { controller.detach(previewId) } }
}

/** Edit the overlays that are drawn into the live stream: text, position, size, opacity, show/hide, delete. */
@Composable
fun OverlayEditorPanel(
    layers: List<OverlayLayerModel>,
    onUpdate: (String, (OverlayLayerModel) -> OverlayLayerModel) -> Unit,
    onRemove: (String) -> Unit,
    onAddText: (String) -> Unit,
) {
    var newText by remember { mutableStateOf("") }
    Surface(
        color = TgkPalette.SurfacePanel,
        border = BorderStroke(1.dp, TgkPalette.BorderHairline),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(TgkI18n.t("Overlays (shown in the stream)", "Overlays (stream me dikhte hain)"), style = MaterialTheme.typography.titleSmall, color = TgkPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(
                TgkI18n.t("Whatever you change here shows immediately in both the preview and the live stream.", "Yahan jo badlo wo preview aur live stream dono me turant dikhta hai."),
                style = MaterialTheme.typography.labelSmall,
                color = TgkPalette.TextSecondary,
            )
            layers.forEach { layer ->
                var open by remember(layer.id) { mutableStateOf(false) }
                Surface(color = TgkPalette.SurfaceSubtle, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                layer.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = TgkPalette.TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = layer.visible, onCheckedChange = { v -> onUpdate(layer.id) { it.copy(visible = v) } })
                            TextButton(onClick = { open = !open }) { Text(if (open) "Band" else "Edit", color = TgkPalette.NeonCyan) }
                        }
                        if (open) {
                            OutlinedTextField(
                                value = layer.textContent,
                                onValueChange = { v -> onUpdate(layer.id) { it.copy(textContent = v.take(42), title = v.take(42).ifBlank { it.title }) } },
                                label = { Text("Text") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = layer.subtext,
                                onValueChange = { v -> onUpdate(layer.id) { it.copy(subtext = v.take(48)) } },
                                label = { Text(TgkI18n.t("Small text", "Chhota text")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            LabeledSlider("Left-Right", layer.positionXPercent, 0f..100f) { v -> onUpdate(layer.id) { it.copy(positionXPercent = v) } }
                            LabeledSlider(TgkI18n.t("Up-Down", "Upar-Neeche"), layer.positionYPercent, 0f..100f) { v -> onUpdate(layer.id) { it.copy(positionYPercent = v) } }
                            LabeledSlider("Size", layer.scale, 0.25f..2.5f) { v -> onUpdate(layer.id) { it.copy(scale = v) } }
                            LabeledSlider("Opacity", layer.opacity, 0f..1f) { v -> onUpdate(layer.id) { it.copy(opacity = v) } }
                            TextButton(onClick = { onRemove(layer.id) }) { Text(TgkI18n.t("Delete overlay", "Overlay hatao"), color = TgkPalette.SignalCritical) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newText,
                    onValueChange = { newText = it.take(42) },
                    label = { Text("Naya text overlay") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { onAddText(newText); newText = "" },
                    border = BorderStroke(1.dp, TgkPalette.NeonCyan),
                ) { Text(TgkI18n.t("Add", "Jodo"), color = TgkPalette.NeonCyan) }
            }
        }
    }
}

@Composable
internal fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val shown = if (range.endInclusive - range.start > 10f) "%.0f".format(value) else "%.2f".format(value)
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Prism.TextSecondary)
            Text(shown, style = MaterialTheme.typography.labelMedium, color = Prism.TextPrimary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Prism.NeonLime,
                activeTrackColor = Prism.NeonLime.copy(alpha = 0.6f),
                inactiveTrackColor = Prism.HairlineBorder,
            ),
        )
    }
}

/** TgkI18n.t("Which game do you want to stream?", "Kaunsa game live karna hai?") - searchable list of installed apps (games first). */
@Composable
fun GamePickerDialog(
    apps: List<GameInfo>,
    onPick: (GameInfo) -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps else apps.filter { it.label.contains(query, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(TgkI18n.t("Which game do you want to stream?", "Kaunsa game live karna hai?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(TgkI18n.t("Search", "Dhundo")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (apps.isEmpty()) {
                    Text(TgkI18n.t("Loading apps...", "Apps load ho rahe hain..."), style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        TextButton(onClick = { onPick(app) }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (app.isGame) "🎮  ${app.label}" else app.label,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onSkip) { Text(TgkI18n.t("No game (entire screen)", "Bina game ke (poori screen)")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
