package io.github.kkrampis.bibletrack.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Same deep slate background as the other apps in this repo, with a warm gold accent.
private val Gold = Color(0xFFE9C46A)
private val GoldDeep = Color(0xFF8A5A00)

private val DarkColors = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF3D2A00),
    primaryContainer = Color(0xFF5A4300),
    onPrimaryContainer = Color(0xFFFFDF9E),
    secondary = Color(0xFF9CCBFB),
    onSecondary = Color(0xFF003258),
    secondaryContainer = Color(0xFF1F3A55),
    onSecondaryContainer = Color(0xFFD1E4FF),
    tertiary = Color(0xFF81C995),
    tertiaryContainer = Color(0xFF1E4D2B),
    onTertiaryContainer = Color(0xFFB7F0C4),
    error = Color(0xFFF87171),
    background = Color(0xFF0D0F12),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF0D0F12),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF1C2130),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainer = Color(0xFF141720),
    surfaceContainerHigh = Color(0xFF1C2130),
    surfaceContainerHighest = Color(0xFF252D3D),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF252D3D),
)

private val LightColors = lightColorScheme(
    primary = GoldDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDF9E),
    onPrimaryContainer = Color(0xFF2B1D00),
    secondary = Color(0xFF2E6197),
    secondaryContainer = Color(0xFFD1E4FF),
    tertiary = Color(0xFF188038),
    tertiaryContainer = Color(0xFFB7F0C4),
    onTertiaryContainer = Color(0xFF00210B),
    background = Color(0xFFFAF8F2),
    surface = Color(0xFFFAF8F2),
    surfaceVariant = Color(0xFFEDE7DA),
)

@Composable
fun BibleTrackTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
