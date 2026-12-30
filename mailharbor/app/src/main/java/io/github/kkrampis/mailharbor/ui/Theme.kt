package io.github.kkrampis.mailharbor.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Same deep slate background as the other apps in this repo, with a harbor-blue accent.
private val DarkColors = darkColorScheme(
    primary = Color(0xFF8AB4F8),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF1F3B63),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF5CC8E8),
    onSecondary = Color(0xFF00344A),
    secondaryContainer = Color(0xFF1E3A4C),
    onSecondaryContainer = Color(0xFFC2E7FF),
    tertiary = Color(0xFF81C995),
    error = Color(0xFFF87171),
    background = Color(0xFF0D0F12),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF0D0F12),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF1C2130),
    onSurfaceVariant = Color(0xFF9FB0C7),
    surfaceContainerLow = Color(0xFF11141A),
    surfaceContainer = Color(0xFF141720),
    surfaceContainerHigh = Color(0xFF1C2130),
    surfaceContainerHighest = Color(0xFF252D3D),
    outline = Color(0xFF4A5A73),
    outlineVariant = Color(0xFF252D3D),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF00677F),
    secondaryContainer = Color(0xFFC2E7FF),
    onSecondaryContainer = Color(0xFF001D35),
    tertiary = Color(0xFF188038),
    background = Color(0xFFFAFBFD),
    surface = Color(0xFFFAFBFD),
    onSurfaceVariant = Color(0xFF444C5C),
    surfaceContainerLow = Color(0xFFF4F7FB),
    surfaceContainer = Color(0xFFF0F4F9),
    surfaceContainerHigh = Color(0xFFE9EEF6),
    surfaceContainerHighest = Color(0xFFE0E6EF),
)

@Composable
fun MailHarborTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
