package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val HassanDarkColorScheme = darkColorScheme(
    primary = CyanHighlight,
    onPrimary = DeepNavyBg,
    primaryContainer = ElectricBlueDark,
    onPrimaryContainer = CrispWhite,
    secondary = ElectricBlue,
    onSecondary = CrispWhite,
    secondaryContainer = ElevatedPanel,
    onSecondaryContainer = CyanHighlight,
    tertiary = VioletAccent,
    onTertiary = CrispWhite,
    tertiaryContainer = Color(0xFF2C1B5E),
    onTertiaryContainer = VioletSoft,
    background = DeepNavyBg,
    onBackground = CrispWhite,
    surface = CharcoalSurface,
    onSurface = CrispWhite,
    surfaceVariant = CharcoalSurfaceVariant,
    onSurfaceVariant = SoftGray,
    surfaceContainerLowest = DeepNavyBg,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = CharcoalSurfaceVariant,
    surfaceContainerHigh = ElevatedPanel,
    surfaceContainerHighest = Color(0xFF213158),
    outline = OutlineGlow,
    outlineVariant = Color(0xFF1B294A),
    error = CoralError,
    onError = DeepNavyBg
)

private val HassanShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HassanAiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = HassanDarkColorScheme,
        typography = Typography,
        shapes = HassanShapes,
        content = content
    )
}
