package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CodeZeroColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = ObsidianBase,
    primaryContainer = CyanDeep,
    onPrimaryContainer = TextPrimary,
    secondary = IndigoThinking,
    onSecondary = ObsidianBase,
    tertiary = TealSpeaking,
    onTertiary = ObsidianBase,
    background = ObsidianBase,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBase,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianHigh,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorder,
    error = CoralAlert,
    onError = ObsidianBase
)

private val CodeZeroShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun CodeZeroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CodeZeroColorScheme,
        typography = CodeZeroTypography,
        shapes = CodeZeroShapes,
        content = content
    )
}
