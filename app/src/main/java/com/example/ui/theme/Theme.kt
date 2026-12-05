package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val VpnDarkColorScheme =
  darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnElectricCyan,
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = NeonEmerald,
    onSecondary = OnElectricCyan,
    secondaryContainer = DeepEmeraldContainer,
    onSecondaryContainer = NeonEmerald,
    tertiary = AmberPulse,
    onTertiary = OnElectricCyan,
    tertiaryContainer = DeepAmberContainer,
    onTertiaryContainer = AmberPulse,
    background = ObsidianBg,
    onBackground = SlateTextPrimary,
    surface = ObsidianSurface,
    onSurface = SlateTextPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = SlateTextSecondary,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceBright,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorder,
    error = CoralError,
    onError = SlateTextPrimary,
    errorContainer = DeepErrorContainer,
    onErrorContainer = CoralError,
  )

@Composable
fun PaoTmVpnTheme(
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = VpnDarkColorScheme,
    typography = AppTypography,
    content = content,
  )
}
