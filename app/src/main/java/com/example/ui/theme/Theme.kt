package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val KeyForgeColorScheme = darkColorScheme(
    primary = KfIndigoPrimary,
    onPrimary = KfTextPrimary,
    primaryContainer = KfConfigBlue,
    onPrimaryContainer = KfTextPrimary,
    secondary = KfCyanAccent,
    onSecondary = KfMidnight,
    secondaryContainer = KfPanelElevated,
    onSecondaryContainer = KfCyanSoft,
    tertiary = KfMagentaMacro,
    onTertiary = KfTextPrimary,
    tertiaryContainer = KfMagentaDeep,
    onTertiaryContainer = KfTextPrimary,
    background = KfMidnight,
    onBackground = KfTextPrimary,
    surface = KfNavySurface,
    onSurface = KfTextPrimary,
    surfaceVariant = KfPanelSurface,
    onSurfaceVariant = KfTextSecondary,
    surfaceContainerLowest = KfMidnight,
    surfaceContainerLow = KfNavySurface,
    surfaceContainer = KfPanelSurface,
    surfaceContainerHigh = KfPanelElevated,
    surfaceContainerHighest = KfConfigBlue,
    outline = KfOutlineSubtle,
    outlineVariant = KfOutlineGlow,
    error = KfCoralError,
    onError = KfTextPrimary
)

val KeyForgeShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun KeyForgeTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = KeyForgeColorScheme,
        typography = Typography,
        shapes = KeyForgeShapes,
        content = content
    )
}
