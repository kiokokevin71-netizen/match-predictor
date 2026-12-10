package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MatchPredictorDarkScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = GraphiteBg,
    primaryContainer = ElevatedGlass,
    onPrimaryContainer = CyanAccent,
    secondary = ElectricBlue,
    onSecondary = TextPrimary,
    secondaryContainer = CharcoalPanel,
    onSecondaryContainer = TextPrimary,
    tertiary = EmeraldPositive,
    onTertiary = GraphiteBg,
    background = GraphiteBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = CharcoalPanel,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = GraphiteBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = CharcoalPanel,
    surfaceContainerHigh = ElevatedGlass,
    outline = SubtleBorder,
    outlineVariant = SubtleBorder,
    error = CrimsonNegative,
    onError = TextPrimary,
    errorContainer = CrimsonSurface,
    onErrorContainer = CrimsonNegative
)

val MatchPredictorShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MatchPredictorTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MatchPredictorDarkScheme,
        typography = MatchPredictorTypography,
        shapes = MatchPredictorShapes,
        content = content
    )
}
