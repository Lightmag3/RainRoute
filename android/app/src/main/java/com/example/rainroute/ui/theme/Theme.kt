package com.example.rainroute.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFB1C8EB),
    onPrimary = Color(0xFF203751),
    primaryContainer = Color(0xFF2E4770),
    onPrimaryContainer = Color(0xFFE9EFF7),
    background = Color(0xFF161D28),
    surface = Color(0xFF212B39),
    surfaceContainerLow = Color(0xFF263246),
    onBackground = Color(0xFFE9EFF7),
    onSurface = Color(0xFFE9EFF7),
    onSurfaceVariant = Color(0xFFC2CCDC),
    outlineVariant = Color(0xFF516173)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF44628F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9EFF7),
    onPrimaryContainer = Color(0xFF2E4770),
    background = Color(0xFFF6F8FB),
    surface = Color.White,
    surfaceContainerLow = Color(0xFFF1F4FA),
    onBackground = Color(0xFF1E2838),
    onSurface = Color(0xFF1E2838),
    onSurfaceVariant = Color(0xFF526174),
    outlineVariant = Color(0xFFDAE2EC)
)

@Composable
fun RainRouteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        content = content
    )
}