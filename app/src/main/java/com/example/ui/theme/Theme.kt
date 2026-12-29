package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FlowDarkColorScheme = darkColorScheme(
    primary = FlowCyan,
    onPrimary = FlowOnCyan,
    primaryContainer = FlowCyanContainer,
    onPrimaryContainer = FlowCyan,
    secondary = FlowViolet,
    onSecondary = FlowOnViolet,
    secondaryContainer = FlowVioletContainer,
    onSecondaryContainer = FlowViolet,
    tertiary = FlowAmber,
    onTertiary = ObsidianBg,
    tertiaryContainer = FlowAmberContainer,
    onTertiaryContainer = FlowAmber,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = GraphiteCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = GraphiteCard,
    surfaceContainerHigh = CharcoalDock,
    surfaceContainerHighest = ColorBridge.Elevated,
    outline = HairlineBorder,
    outlineVariant = ColorBridge.SubtleBorder,
    error = FlowError,
    onError = ObsidianBg,
    errorContainer = FlowErrorContainer,
    onErrorContainer = FlowError,
)

private object ColorBridge {
    val Elevated = androidx.compose.ui.graphics.Color(0xFF2B3244)
    val SubtleBorder = androidx.compose.ui.graphics.Color(0xFF1E2433)
}

val FlowShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun FlowStudioTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FlowDarkColorScheme,
        typography = FlowTypography,
        shapes = FlowShapes,
        content = content,
    )
}
