package com.tgk.studio.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val TgkDarkColorScheme = darkColorScheme(
    primary = TgkPalette.NeonCyan,
    onPrimary = TgkPalette.OnNeonCyan,
    primaryContainer = TgkPalette.ElectricBlue,
    onPrimaryContainer = TgkPalette.OnElectricBlue,
    secondary = TgkPalette.ElectricBlue,
    onSecondary = TgkPalette.OnElectricBlue,
    secondaryContainer = TgkPalette.SurfaceElevated,
    onSecondaryContainer = TgkPalette.TextPrimary,
    tertiary = TgkPalette.AccentPurple,
    onTertiary = TgkPalette.OnAccentPurple,
    background = TgkPalette.Background,
    onBackground = TgkPalette.TextPrimary,
    surface = TgkPalette.SurfacePanel,
    onSurface = TgkPalette.TextPrimary,
    surfaceVariant = TgkPalette.SurfaceElevated,
    onSurfaceVariant = TgkPalette.TextSecondary,
    outline = TgkPalette.BorderHairline,
    outlineVariant = TgkPalette.SurfaceElevated,
    error = TgkPalette.SignalCritical,
    onError = TgkPalette.TextPrimary,
)

val LocalTgkColors = staticCompositionLocalOf { TgkExtendedColors() }
val LocalTgkSpacing = staticCompositionLocalOf { TgkSpacing() }

object TgkStudioTheme {
    val colors: TgkExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalTgkColors.current

    val spacing: TgkSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalTgkSpacing.current
}

@Composable
fun TgkTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalTgkColors provides TgkExtendedColors(),
        LocalTgkSpacing provides TgkSpacing(),
    ) {
        MaterialTheme(
            colorScheme = TgkDarkColorScheme,
            typography = TgkTypography,
            shapes = TgkShapes,
            content = content,
        )
    }
}
