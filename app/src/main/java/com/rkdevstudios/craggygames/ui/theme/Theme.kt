package com.rkdevstudios.craggygames.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Theme colors. The values are the exact reference-design tokens from
 * [Palette] - the legacy names below are kept because other screens
 * (GameScreen) reference them.
 */
val DeepSpace = Palette.Background // #0A0F1E
val CardSurface = Palette.Surface // #111827
val CardSurfaceHigh = Palette.ChipDark // #1F2937
val NeonBlue = Palette.PrimaryBlue // #00D0FF
val NeonPurple = Palette.PrimaryPurple // #A855F7
val NeonCyan = Palette.PrimaryBlue // legacy tertiary now maps to the primary blue
val FavoriteRed = Palette.AccentPink // #EC4899
val TextPrimary = Palette.TextPrimary // #FFFFFF
val TextSecondary = Palette.TextSecondary // #A0A7B8

private val DarkColors = darkColorScheme(
    primary = Palette.PrimaryBlue,
    onPrimary = Color.White,
    secondary = Palette.PrimaryPurple,
    onSecondary = Color.White,
    tertiary = Palette.AccentPink,
    background = Palette.Background,
    onBackground = Palette.TextPrimary,
    surface = Palette.Surface,
    onSurface = Palette.TextPrimary,
    onSurfaceVariant = Palette.TextSecondary,
    surfaceVariant = Palette.ChipDark,
    surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.ChipDark,
)

/**
 * The app is intentionally dark-themed in both system modes
 * (matching the launch theme in themes.xml / values-night).
 */
@Composable
fun CraggyGamesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content,
    )
}
