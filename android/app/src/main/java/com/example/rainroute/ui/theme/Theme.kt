package com.example.rainroute.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = Navy,
    onPrimary = Color.White,
    primaryContainer = NavyTint,
    onPrimaryContainer = NavyDeep,
    secondary = NavyDeep,
    onSecondary = Color.White,
    secondaryContainer = NavyTint,
    onSecondaryContainer = NavyDeep,
    tertiary = NavyDeep,
    onTertiary = Color.White,
    background = Background,
    onBackground = Ink,
    inverseSurface = NavyDeep,
    inverseOnSurface = Color.White,
    // The panel and the account pages.
    surface = Background,
    onSurface = Ink,
    surfaceVariant = NavyMist,
    onSurfaceVariant = Muted,
    // Cards sit on the panel in white.
    surfaceContainerLowest = CardWhite,
    surfaceContainerLow = CardWhite,
    surfaceContainer = CardWhite,
    surfaceContainerHigh = NavyMist,
    surfaceContainerHighest = NavyTint,
    outline = Line,
    outlineVariant = LineSoft,
    error = ErrorRed,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = NavyLight,
    onPrimary = NavyNight,
    primaryContainer = NavyDeep,
    onPrimaryContainer = NavyTint,
    secondary = NavyLight,
    onSecondary = NavyNight,
    secondaryContainer = NavyDeep,
    onSecondaryContainer = NavyTint,
    tertiary = NavyLight,
    onTertiary = NavyNight,
    background = NightBackground,
    onBackground = NightInk,
    inverseSurface = NavyNight,
    inverseOnSurface = NightInk,
    surface = NightSurface,
    onSurface = NightInk,
    surfaceVariant = NightCard,
    onSurfaceVariant = NightMuted,
    surfaceContainerLowest = NightCard,
    surfaceContainerLow = NightCard,
    surfaceContainer = NightCard,
    surfaceContainerHigh = NightCard,
    surfaceContainerHighest = NavyDeep,
    outline = NightLine,
    outlineVariant = NightLineSoft,
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410)
)

// The app's own navy colours always, also on Android 12+ where Material would otherwise
// take its colours from the wallpaper.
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
