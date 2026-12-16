package com.tgk.studio.core.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/**
 * TGK "dark-prism" design tokens (OLED black, smoked glass, neon lime accent, cyan->violet rim glow).
 * Used by the redesigned screens; the older [TgkPalette] stays for screens not redesigned yet.
 */
object Prism {
    val ObsidianBg = Color(0xFF08090D)
    /** 86% alpha: floating HUD, bottom sheets. */
    val SmokedGlass = Color(0xDB14161F)
    val GraphiteCard = Color(0xFF1B1E2A)
    val NeonLime = Color(0xFFE2FF00)
    val PrismCyan = Color(0xFF00F0FF)
    val PrismViolet = Color(0xFF8B5CF6)
    val BroadcastCrimson = Color(0xFFFF2A4B)
    val NeonMint = Color(0xFF00E676)
    val SignalAmber = Color(0xFFFFB020)

    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF9CA3B5)
    val HairlineBorder = Color(0x1AFFFFFF)

    /** Cyan -> violet rim used on highlighted cards and sliders. */
    val RimBrush: Brush = Brush.linearGradient(listOf(PrismCyan, PrismViolet))

    /** Tabular numbers for timers, viewer counts, bitrate/FPS. */
    val Tabular = TextStyle(fontFeatureSettings = "tnum")
}
