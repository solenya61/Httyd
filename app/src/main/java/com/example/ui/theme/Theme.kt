package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SkarvikColorScheme = darkColorScheme(
  primary = AmberBeacon,
  onPrimary = NordicAbyss,
  primaryContainer = EmberDeep,
  onPrimaryContainer = AmberBeaconGlow,
  secondary = FrostTeal,
  onSecondary = NordicAbyss,
  secondaryContainer = FrostTealDeep,
  onSecondaryContainer = FrostTeal,
  tertiary = SuccessJade,
  onTertiary = NordicAbyss,
  background = NordicAbyss,
  onBackground = NordicMist,
  surface = NordicSlate,
  onSurface = NordicMist,
  surfaceVariant = NordicSlateElevated,
  onSurfaceVariant = NordicMistMuted,
  outline = GlassBorder,
  error = WarningCoral,
  onError = NordicAbyss,
)

private val SkarvikShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(24.dp),
  extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun SkarvikTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = SkarvikColorScheme,
    typography = Typography,
    shapes = SkarvikShapes,
    content = content,
  )
}
