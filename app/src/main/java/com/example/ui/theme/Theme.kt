package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AyraDarkColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = DeepNavyBg,
    primaryContainer = SurfaceElevatedDark,
    onPrimaryContainer = TextPrimary,
    secondary = NeonPurple,
    onSecondary = TextPrimary,
    secondaryContainer = MidnightNavy,
    onSecondaryContainer = TextSecondary,
    tertiary = VibrantMagenta,
    background = DeepNavyBg,
    onBackground = TextPrimary,
    surface = SurfaceCardDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevatedDark,
    onSurfaceVariant = TextSecondary,
    outline = OutlineGlow,
    error = StatusErrorRed,
    onError = TextPrimary
)

@Composable
fun AyraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AyraDarkColorScheme,
        typography = AyraTypography,
        content = content
    )
}
