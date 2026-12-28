package com.tgk.studio.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgk.studio.core.ui.theme.Prism

/** 16dp rounded dark card with a 1dp hairline border; [isHighlighted] swaps it for the cyan->violet glow border. */
@Composable
fun PrismGlassCard(
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val borderMod = if (isHighlighted) {
        Modifier.border(1.5.dp, Prism.RimBrush, shape)
    } else {
        Modifier.border(BorderStroke(1.dp, Prism.HairlineBorder), shape)
    }
    Column(
        modifier = modifier
            .then(if (isHighlighted) Modifier.shadow(14.dp, shape, ambientColor = Prism.PrismCyan, spotColor = Prism.PrismViolet) else Modifier)
            .clip(shape)
            .background(Prism.GraphiteCard)
            .then(borderMod),
        content = content,
    )
}

/** Full-width 52dp neon-lime pill with bold dark text and a soft glow. */
@Composable
fun PrismPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(50)
    val bg = if (enabled) Prism.NeonLime else Prism.NeonLime.copy(alpha = 0.35f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .then(if (enabled) Modifier.shadow(16.dp, shape, ambientColor = Prism.NeonLime, spotColor = Prism.NeonLime) else Modifier)
            .clip(shape)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Prism.ObsidianBg, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
    }
}

/** Sleek pill switch: lime track when ON, muted graphite when OFF. */
@Composable
fun PrismToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val track by animateColorAsState(if (checked) Prism.NeonLime else Color(0xFF3A3F52), label = "track")
    val thumbOffset by animateDpAsState(if (checked) 20.dp else 2.dp, label = "thumb")
    Box(
        modifier = modifier
            .width(46.dp)
            .height(26.dp)
            .clip(CircleShape)
            .background(track)
            .clickable { onCheckedChange(!checked) },
    ) {
        Box(
            Modifier
                .offset(x = thumbOffset, y = 2.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) Prism.ObsidianBg else Color(0xFFD1D5E0)),
        )
    }
}

/** 24dp-rounded selectable chip with an optional icon. */
@Composable
fun PrismPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(24.dp)
    val fg = if (selected) Prism.ObsidianBg else Prism.TextPrimary
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) Prism.NeonLime else Color.Transparent)
            .border(1.dp, if (selected) Prism.NeonLime else Prism.HairlineBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Text(label, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
    }
}

/** Bordered glass pill such as "TGK STUDIO ●". */
@Composable
fun PrismBadge(text: String, modifier: Modifier = Modifier, dot: Color? = Prism.NeonLime) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .border(1.dp, Prism.HairlineBorder, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 0.8.sp)
        if (dot != null) Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
    }
}

/** Back arrow + title on the left, [trailing] (usually a [PrismBadge]) on the right. */
@Composable
fun PrismTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Prism.TextPrimary) }
        Text(
            title,
            color = Prism.TextPrimary,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 20.sp,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        trailing()
        Spacer(Modifier.width(8.dp))
    }
}

/** Modal bottom sheet in smoked glass with 22dp top corners and a drag handle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrismBottomSheetContainer(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Prism.SmokedGlass,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        dragHandle = {
            Box(
                Modifier
                    .padding(vertical = 10.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Prism.HairlineBorder.copy(alpha = 0.35f)),
            )
        },
        content = content,
    )
}

/** Ultra-thin subtle Indian tricolor accent line (classy, lightweight, non-intrusive). */
@Composable
fun TricolorStrip(
    modifier: Modifier = Modifier,
    heightDp: Int = 2,
) {
    Row(
        modifier = modifier
            .height(heightDp.dp)
            .clip(RoundedCornerShape(50)),
    ) {
        Box(Modifier.weight(1f).height(heightDp.dp).background(Color(0xFFFF9933)))
        Box(Modifier.weight(1f).height(heightDp.dp).background(Color(0xFFFFFFFF)))
        Box(Modifier.weight(1f).height(heightDp.dp).background(Color(0xFF138808)))
    }
}

/** Compact "MADE IN INDIA" dark-glass badge with a razor-thin tricolor bottom strip. */
@Composable
fun MadeInIndiaPill(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF141926))
            .border(1.dp, Prism.HairlineBorder, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "MADE IN INDIA",
            color = Color(0xFFE5EAF2),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        TricolorStrip(modifier = Modifier.width(42.dp), heightDp = 2)
    }
}
