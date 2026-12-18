package com.tgk.studio.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Unified TGK 5.0 brand and surface palette shared across TGK STUDIO and TGK RETRO.
 * Tuned for midnight obsidian legibility with vibrant purple, magenta, cyan, and coral accents.
 */
object TgkPalette {
    // Unified TGK 5.0 midnight obsidian canvas & glass card surfaces
    val Background = Color(0xFF08090D)
    val SurfacePanel = Color(0xFF14161F)
    val SurfaceElevated = Color(0xFF1B1E2A)
    val SurfaceSubtle = Color(0xFF0F1119)
    val BorderHairline = Color(0xFF2A2E3F)

    // Unified TGK 5.0 brand accents (purple-magenta gradient, cyan X accent, coral-red CTA)
    val NeonCyan = Color(0xFFE2FF00) // Prism lime (name kept so every older screen picks it up)
    val ElectricBlue = Color(0xFF7C5CFF)
    val AccentPurple = Color(0xFFA855F7)
    val AccentMagenta = Color(0xFFEC4899)
    val ActionCoral = Color(0xFFE9453A)

    // On-accent foregrounds
    val OnNeonCyan = Color(0xFF111400)
    val OnElectricBlue = Color(0xFFFFFFFF)
    val OnAccentPurple = Color(0xFFFFFFFF)

    // Text hierarchy
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF9CA3B5)
    val TextMuted = Color(0xFF64748B)

    // Semantic broadcast telemetry colors (always paired with explicit text labels)
    val SignalLive = Color(0xFFFF2A4B)
    val SignalNominal = Color(0xFF10B981)
    val SignalWarning = Color(0xFFF59E0B)
    val SignalCritical = Color(0xFFEF4444)
}

@Immutable
data class TgkExtendedColors(
    val panelSurface: Color = TgkPalette.SurfacePanel,
    val elevatedSurface: Color = TgkPalette.SurfaceElevated,
    val subtleSurface: Color = TgkPalette.SurfaceSubtle,
    val hairlineBorder: Color = TgkPalette.BorderHairline,
    val neonCyan: Color = TgkPalette.NeonCyan,
    val electricBlue: Color = TgkPalette.ElectricBlue,
    val accentPurple: Color = TgkPalette.AccentPurple,
    val accentMagenta: Color = TgkPalette.AccentMagenta,
    val actionCoral: Color = TgkPalette.ActionCoral,
    val signalLive: Color = TgkPalette.SignalLive,
    val signalNominal: Color = TgkPalette.SignalNominal,
    val signalWarning: Color = TgkPalette.SignalWarning,
    val signalCritical: Color = TgkPalette.SignalCritical,
    val textMuted: Color = TgkPalette.TextMuted,
)
