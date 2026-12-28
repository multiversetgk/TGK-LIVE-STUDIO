package com.tgk.studio.feature.livestudio

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.components.PrismBottomSheetContainer
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPrimaryButton
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.audio.AudioDeviceCategory
import com.tgk.studio.domain.audio.AudioStudioState
import kotlin.math.roundToInt

/** Prism-style Audio Mixer: input source, mic and game volume with level meters, noise suppression, sync, monitor. */
@Composable
fun AudioMixerSheet(
    audio: AudioStudioState,
    micLevelDbfs: Float,
    live: Boolean,
    onSelectMic: (String) -> Unit,
    onMicVolume: (Int) -> Unit,
    onGameVolume: (Int) -> Unit,
    onToggleMicMute: () -> Unit,
    onNoiseSuppression: (Boolean) -> Unit,
    onAvSync: (Int) -> Unit,
    onMonitor: (Boolean) -> Unit,
    onOverlays: () -> Unit,
    onScenes: () -> Unit,
    onDismiss: () -> Unit,
    audioDucking: Boolean = false,
    onAudioDucking: ((Boolean) -> Unit)? = null,
) {
    val mic = audio.inputBuses.firstOrNull { it.busId == AudioStudioState.BUS_MICROPHONE }
    val game = audio.inputBuses.firstOrNull { it.busId == AudioStudioState.BUS_INTERNAL_AUDIO }
    var showSync by remember { mutableStateOf(false) }

    if (showSync) {
        var v by remember { mutableFloatStateOf(audio.avSyncOffsetMs.toFloat()) }
        AlertDialog(
            onDismissRequest = { showSync = false },
            containerColor = Prism.GraphiteCard,
            title = { Text(TgkI18n.t("Audio Sync", "Audio Sync"), color = Prism.TextPrimary) },
            text = {
                Column {
                    Text("${v.roundToInt()} ms", color = Prism.NeonLime, fontWeight = FontWeight.Bold)
                    Slider(
                        value = v, onValueChange = { v = it.roundToInt().toFloat() }, valueRange = -250f..250f,
                        colors = SliderDefaults.colors(thumbColor = Prism.NeonLime, activeTrackColor = Prism.NeonLime),
                    )
                    Text(
                        TgkI18n.t("Negative = audio earlier, positive = audio later.", "Minus = audio pehle, plus = audio baad me."),
                        color = Prism.TextSecondary, fontSize = 12.sp,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { onAvSync(v.roundToInt()); showSync = false }) { Text("OK", color = Prism.NeonLime) } },
            dismissButton = { TextButton(onClick = { showSync = false }) { Text(TgkI18n.t("Cancel", "Nahi"), color = Prism.TextSecondary) } },
        )
    }

    PrismBottomSheetContainer(onDismiss = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(TgkI18n.t("Audio Mixer", "Audio Mixer (awaaz)"), color = Prism.TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, modifier = Modifier.weight(1f))
                if (live) {
                    Row(
                        Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, Prism.NeonMint, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Prism.NeonMint))
                        Text(TgkI18n.t("Live Output", "Live output"), color = Prism.NeonMint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SheetTab("Audio Mixer", true, {})
                SheetTab("Overlays", false, onOverlays)
                SheetTab("Scenes", false, onScenes)
            }

            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("INPUT SOURCE", color = Prism.TextSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Triple(TgkI18n.t("Phone Mic", "Phone Mic"), Icons.Outlined.Mic, listOf(AudioDeviceCategory.INTERNAL_MIC)),
                            Triple("External Mic (3.5mm)", Icons.Outlined.Mic, listOf(AudioDeviceCategory.WIRED_HEADSET_MIC)),
                            Triple("USB-C Mic", Icons.Outlined.Usb, listOf(AudioDeviceCategory.USB_C_MIC, AudioDeviceCategory.USB_AUDIO_INTERFACE)),
                            Triple("Bluetooth Mic", Icons.Outlined.Bluetooth, listOf(AudioDeviceCategory.BLUETOOTH_MIC)),
                        ).forEach { (label, icon, cats) ->
                            val dev = audio.inputDevices.firstOrNull { it.category in cats && it.isConnected && it.isSupported }
                            val selected = dev != null && dev.deviceId == audio.selectedMicDeviceId
                            SourceChip(label, icon, selected, dev != null) { dev?.let { onSelectMic(it.deviceId) } }
                        }
                    }
                }
            }

            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (mic?.isMuted == true) Icons.Outlined.MicOff else Icons.Outlined.Mic, null,
                            tint = if (mic?.isMuted == true) Prism.BroadcastCrimson else Prism.TextPrimary,
                            modifier = Modifier.size(26.dp).clip(CircleShape).clickable(onClick = onToggleMicMute),
                        )
                        Text(
                            TgkI18n.t("Microphone Volume", "Microphone Volume"),
                            color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            modifier = Modifier.weight(1f).padding(start = 10.dp),
                        )
                        Text(
                            "${mic?.volumePercent ?: 100}% • ${if (mic?.isMuted == true) TgkI18n.t("Muted", "Mute") else TgkI18n.t("Active", "Active")}",
                            color = Prism.TextSecondary, fontSize = 13.sp,
                        )
                    }
                    PrismSlider((mic?.volumePercent ?: 100).toFloat(), 0f, 150f, Brush.horizontalGradient(listOf(Prism.NeonLime, Prism.NeonLime)), Prism.NeonLime) { onMicVolume(it.roundToInt()) }
                    LedMeter(if (mic?.isMuted == true) -96f else micLevelDbfs)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val ns = mic?.dsp?.noiseSuppressionEnabled == true
                        ActionChip("Noise Suppression", Icons.Outlined.Security, active = ns) { onNoiseSuppression(!ns) }
                        ActionChip("Audio Sync (${audio.avSyncOffsetMs}ms)", Icons.Outlined.Timer, active = false) { showSync = true }
                        ActionChip("Monitor Audio", Icons.Outlined.Headphones, active = audio.monitoringEnabled) { onMonitor(!audio.monitoringEnabled) }
                    }
                    audio.monitoringBlockedReason?.let { Text(it, color = Prism.SignalAmber, fontSize = 11.sp) }
                }
            }

            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.SportsEsports, null, tint = Prism.TextPrimary, modifier = Modifier.size(26.dp))
                        Text(
                            TgkI18n.t("Internal Game Audio", "Internal Game Audio"),
                            color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            modifier = Modifier.weight(1f).padding(start = 10.dp),
                        )
                        Text(
                            "${game?.volumePercent ?: 85}% • ${if (game?.isAvailable == false) TgkI18n.t("Unavailable", "Available nahi") else TgkI18n.t("Normal", "Normal")}",
                            color = Prism.TextSecondary, fontSize = 13.sp,
                        )
                    }
                    PrismSlider((game?.volumePercent ?: 85).toFloat(), 0f, 150f, Brush.horizontalGradient(listOf(Prism.PrismCyan, Prism.NeonMint)), Prism.PrismCyan, enabled = game?.isAvailable != false) { onGameVolume(it.roundToInt()) }
                    LedMeter(game?.rmsDbfs ?: -96f)
                    if (game?.isAvailable == false) {
                        Text(
                            game.unavailableReason ?: TgkI18n.t("Needs Android 10+ and Screen Capture.", "Android 10+ aur Screen Capture chahiye."),
                            color = Prism.SignalAmber, fontSize = 11.sp,
                        )
                    }
                    onAudioDucking?.let { toggleDuck ->
                        ActionChip(
                            label = if (audioDucking) TgkI18n.t("Auto-duck -8dB: ON", "Auto-duck -8dB: ON") else TgkI18n.t("Auto-duck -8dB: OFF", "Auto-duck -8dB: OFF"),
                            icon = Icons.Outlined.SportsEsports,
                            active = audioDucking,
                        ) { toggleDuck(!audioDucking) }
                    }
                }
            }
            PrismPrimaryButton(text = TgkI18n.t("Save & Return to Studio", "Save karke Studio par wapas"), onClick = onDismiss)
        }
    }
}

@Composable
private fun SheetTab(label: String, active: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = if (active) Prism.TextPrimary else Prism.TextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Box(Modifier.padding(top = 6.dp).height(3.dp).fillMaxWidthFraction(if (active) 1f else 0f).background(Prism.NeonLime))
    }
}

private fun Modifier.fillMaxWidthFraction(f: Float): Modifier = if (f > 0f) this.fillMaxWidth(f) else this.size(0.dp)

@Composable
private fun SourceChip(label: String, icon: ImageVector, selected: Boolean, available: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .clip(shape)
            .background(if (selected) Prism.NeonLime.copy(alpha = 0.16f) else Color(0xFF151824))
            .border(1.dp, if (selected) Prism.NeonLime else Prism.HairlineBorder, shape)
            .clickable(enabled = available, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = if (available) Prism.TextPrimary else Prism.TextSecondary.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
        Text(label, color = if (available) Prism.TextPrimary else Prism.TextSecondary.copy(alpha = 0.5f), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (selected) Box(Modifier.size(6.dp).clip(CircleShape).background(Prism.NeonMint))
    }
}

@Composable
private fun ActionChip(label: String, icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val fg = if (active) Prism.ObsidianBg else Prism.TextPrimary
    Row(
        Modifier
            .clip(shape)
            .background(if (active) Prism.NeonLime else Color(0xFF151824))
            .border(1.dp, if (active) Prism.NeonLime else Prism.HairlineBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Slider with a coloured fill track and round thumb; drag or tap anywhere on the track. */
@Composable
fun PrismSlider(
    value: Float,
    min: Float,
    max: Float,
    fill: Brush,
    thumb: Color,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val frac = ((value - min) / (max - min)).coerceIn(0f, 1f)
    fun emit(x: Float) { if (enabled) onChange(min + (x / widthPx).coerceIn(0f, 1f) * (max - min)) }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .pointerInput(enabled) { detectTapGestures { emit(it.x) } }
            .pointerInput(enabled) { detectDragGestures { change, _ -> change.consume(); emit(change.position.x) } },
    ) {
        widthPx = size.width.coerceAtLeast(1f)
        val h = 8.dp.toPx()
        val y = (size.height - h) / 2
        val alpha = if (enabled) 1f else 0.4f
        drawRoundRect(Color(0xFF2A2E3E), Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(fill, Offset(0f, y), Size(size.width * frac, h), CornerRadius(h / 2), alpha = alpha)
        drawCircle(thumb.copy(alpha = alpha), 13.dp.toPx(), Offset(size.width * frac, size.height / 2))
    }
}

/** 44-segment dB meter (-60..0): green, yellow above -12 dB, red above -6 dB. Smoothly animated. */
@Composable
fun LedMeter(levelDbfs: Float) {
    val target = ((levelDbfs + 60f) / 60f).coerceIn(0f, 1f)
    val level by animateFloatAsState(target, label = "meter")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(16.dp)) {
            val n = 44
            val gap = 2.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            for (i in 0 until n) {
                val pos = (i + 1f) / n
                val db = -60f + pos * 60f
                val lit = pos <= level
                val base = when {
                    db > -6f -> Color(0xFFFF2A4B)
                    db > -12f -> Color(0xFFFFE600)
                    else -> Color(0xFF00E676)
                }
                drawRoundRect(base.copy(alpha = if (lit) 1f else 0.22f), Offset(i * (w + gap), 0f), Size(w, size.height), CornerRadius(w / 2))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("-60dB", "-40", "-30", "-12dB", "0 dB").forEach { Text(it, color = Prism.TextSecondary, fontSize = 11.sp) }
        }
    }
}
