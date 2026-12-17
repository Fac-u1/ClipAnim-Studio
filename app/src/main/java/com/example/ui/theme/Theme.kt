package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioColorScheme = darkColorScheme(
    primary = StudioViolet,
    onPrimary = TextPrimary,
    primaryContainer = StudioViolet.copy(alpha = 0.22f),
    onPrimaryContainer = StudioVioletLight,
    secondary = StudioCyan,
    onSecondary = StudioObsidian,
    secondaryContainer = StudioCyan.copy(alpha = 0.18f),
    onSecondaryContainer = StudioCyan,
    tertiary = StudioGold,
    onTertiary = StudioObsidian,
    tertiaryContainer = StudioGold.copy(alpha = 0.18f),
    onTertiaryContainer = StudioGold,
    background = StudioObsidian,
    onBackground = TextPrimary,
    surface = StudioSlate,
    onSurface = TextPrimary,
    surfaceVariant = StudioCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = StudioObsidian,
    surfaceContainerLow = StudioSlate,
    surfaceContainer = StudioCard,
    surfaceContainerHigh = StudioElevated,
    outline = StudioBorder,
    outlineVariant = StudioBorder.copy(alpha = 0.5f),
    error = StudioCrimson,
    onError = StudioObsidian
)

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ClipAnimTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = StudioColorScheme,
        typography = Typography,
        shapes = StudioShapes,
        content = content
    )
}
