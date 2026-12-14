package com.roadwatch.cockpit.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val CockpitColorScheme = darkColorScheme(
    primary = CockpitCyan,
    onPrimary = CockpitNavy,
    secondary = CockpitCyanSoft,
    onSecondary = CockpitTextPrimary,
    background = CockpitNavy,
    onBackground = CockpitTextPrimary,
    surface = CockpitNavySurface,
    onSurface = CockpitTextPrimary,
    surfaceVariant = CockpitNavyElevated,
    onSurfaceVariant = CockpitTextSecondary,
    outline = CockpitBorder,
)

@Composable
fun ROADWATCH20Theme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CockpitColorScheme,
        typography = Typography,
        content = content
    )
}
