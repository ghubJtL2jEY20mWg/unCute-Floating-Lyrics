package com.uncute.floatinglyrics.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val FloatingLyricsDarkColorScheme = darkColorScheme(
  primary = ElectricCyan,
  onPrimary = ObsidianBg,
  primaryContainer = ElectricCyanContainer,
  onPrimaryContainer = ElectricCyan,
  secondary = StudioAmber,
  onSecondary = ObsidianBg,
  secondaryContainer = StudioAmberContainer,
  onSecondaryContainer = StudioAmber,
  tertiary = LiveEmerald,
  onTertiary = ObsidianBg,
  tertiaryContainer = LiveEmeraldContainer,
  onTertiaryContainer = LiveEmerald,
  background = ObsidianBg,
  onBackground = CrispWhite,
  surface = CarbonSurface,
  onSurface = CrispWhite,
  surfaceContainerHigh = CarbonContainerHigh,
  surfaceVariant = CarbonElevated,
  onSurfaceVariant = MutedSlate,
  outline = CarbonBorder,
  outlineVariant = CarbonBorder,
  error = DangerCoral,
  onError = ObsidianBg,
  errorContainer = DangerContainer,
  onErrorContainer = DangerCoral
)

@Composable
fun FloatingLyricsTheme(
  content: @Composable () -> Unit
) {
  MaterialTheme(
    colorScheme = FloatingLyricsDarkColorScheme,
    typography = Typography,
    content = content
  )
}
