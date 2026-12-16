package com.tgk.studio.feature.livestudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.components.PrismBottomSheetContainer
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPrimaryButton
import com.tgk.studio.core.ui.components.PrismToggleSwitch
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.platform.BroadcastPrivacy

/**
 * "Destinations" sheet: choose the logged-in channels to go live on and edit the stream info.
 * Stateless: the host (Live screen or Stream Setup) keeps the form and saves it.
 */
@Composable
fun DestinationsSheet(
    accounts: List<LiveAccountOption>,
    form: GoLiveForm,
    qualityLabel: String?,
    locked: Boolean,
    onToggle: (LiveAccountOption) -> Unit,
    onTitle: (String) -> Unit,
    onDescription: (String) -> Unit,
    onPrivacy: (BroadcastPrivacy) -> Unit,
    onMadeForKids: (Boolean) -> Unit,
    onLowLatency: (Boolean) -> Unit,
    onDvr: (Boolean) -> Unit,
    onAddRtmp: () -> Unit,
    onDismiss: () -> Unit,
    onPickThumbnail: (() -> Unit)? = null,
) {
    PrismBottomSheetContainer(onDismiss = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("Destinations", color = Prism.TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                    Text(
                        TgkI18n.t("Multi-stream simultaneously to all active channels.", "Saare active channels par ek saath live."),
                        color = Prism.TextSecondary, fontSize = 13.sp,
                    )
                }
                Text(
                    "+ Add RTMP",
                    color = Prism.ObsidianBg, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Prism.NeonLime)
                        .clickable(onClick = onAddRtmp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            if (accounts.isEmpty()) {
                PrismGlassCard(Modifier.fillMaxWidth()) {
                    Text(
                        TgkI18n.t(
                            "No account connected. Log in with Google (YouTube) or Facebook in Settings > Accounts, then come back here.",
                            "Koi account connected nahi. Settings > Accounts me Google (YouTube) ya Facebook se login karo, phir yaha aao.",
                        ),
                        color = Prism.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp),
                    )
                }
            }
            accounts.forEach { a ->
                val on = a.formKey() in form.selectedKeys
                PrismGlassCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PlatformBadge(a.platform, 48.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (a.platform == com.tgk.studio.domain.multioutput.DestinationPlatform.YOUTUBE) "YouTube" else "Facebook Live",
                                color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(a.name, color = Prism.TextSecondary, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                                ConnectedPill()
                            }
                        }
                        PrismToggleSwitch(checked = on, onCheckedChange = { if (!locked) onToggle(a) })
                    }
                }
            }

            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Stream Info", color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    PrismField(form.title, onTitle, TgkI18n.t("Stream Title (empty = TGK Live)", "Stream Title (khali = TGK Live)"), singleLine = true, enabled = !locked)
                    PrismField(form.description, onDescription, "Description", singleLine = false, enabled = !locked)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InfoChip(Icons.Outlined.Lock, privacyLabel(form.privacy), Modifier.clickable(enabled = !locked) { onPrivacy(nextPrivacy(form.privacy)) })
                        if (onPickThumbnail != null) {
                            InfoChip(
                                Icons.Outlined.Image,
                                if (form.thumbnailPath == null) "Thumbnail" else "Thumbnail ✓",
                                Modifier.clickable(enabled = !locked) { onPickThumbnail() },
                            )
                        }
                        if (qualityLabel != null) InfoChip(Icons.Outlined.Videocam, qualityLabel, Modifier)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InfoChip(Icons.Outlined.Lock, if (form.madeForKids) TgkI18n.t("Made for kids", "Bachon ke liye") else TgkI18n.t("Not for kids", "Bachon ke liye nahi"), Modifier.clickable(enabled = !locked) { onMadeForKids(!form.madeForKids) })
                        InfoChip(Icons.Outlined.Videocam, if (form.dvr) "DVR on" else "DVR off", Modifier.clickable(enabled = !locked) { onDvr(!form.dvr) })
                        InfoChip(Icons.Outlined.Videocam, if (form.lowLatency) TgkI18n.t("Low latency", "Low latency") else TgkI18n.t("Normal latency", "Normal latency"), Modifier.clickable(enabled = !locked) { onLowLatency(!form.lowLatency) })
                    }
                    Text(
                        TgkI18n.t("YouTube settings: tap a chip to change it. Applies to the next live.", "YouTube settings: chip tap karke badlo. Agli live par lagega."),
                        color = Prism.TextSecondary, fontSize = 11.sp,
                    )
                }
            }
            PrismPrimaryButton(text = "Apply Channels  →", onClick = onDismiss)
        }
    }
}

@Composable
private fun ConnectedPill() {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, Prism.NeonMint, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Prism.NeonMint))
        Text("Connected", color = Prism.NeonMint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun InfoChip(icon: ImageVector, label: String, modifier: Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF151824))
            .border(1.dp, Prism.HairlineBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = Prism.TextSecondary, modifier = Modifier.size(16.dp))
        Text(label, color = Prism.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PrismField(value: String, onChange: (String) -> Unit, label: String, singleLine: Boolean, enabled: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = 1,
        maxLines = if (singleLine) 1 else 3,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Prism.TextPrimary,
            unfocusedTextColor = Prism.TextPrimary,
            disabledTextColor = Prism.TextSecondary,
            focusedBorderColor = Prism.NeonLime,
            unfocusedBorderColor = Prism.HairlineBorder,
            focusedLabelColor = Prism.NeonLime,
            unfocusedLabelColor = Prism.TextSecondary,
            cursorColor = Prism.NeonLime,
        ),
    )
}

private fun privacyLabel(p: BroadcastPrivacy): String = when (p) {
    BroadcastPrivacy.PUBLIC -> "Public"
    BroadcastPrivacy.UNLISTED -> "Unlisted"
    BroadcastPrivacy.PRIVATE -> "Private"
}

private fun nextPrivacy(p: BroadcastPrivacy): BroadcastPrivacy = when (p) {
    BroadcastPrivacy.PUBLIC -> BroadcastPrivacy.UNLISTED
    BroadcastPrivacy.UNLISTED -> BroadcastPrivacy.PRIVATE
    BroadcastPrivacy.PRIVATE -> BroadcastPrivacy.PUBLIC
}
