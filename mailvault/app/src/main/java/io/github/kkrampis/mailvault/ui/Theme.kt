package io.github.kkrampis.mailvault.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Same deep slate background as the other apps in this repo, with a mail-red accent.
private val Red = Color(0xFFF28B82)
private val RedDeep = Color(0xFFC5221F)

private val DarkColors = darkColorScheme(
    primary = Red,
    onPrimary = Color(0xFF601410),
    primaryContainer = Color(0xFF5C2B29),
    onPrimaryContainer = Color(0xFFFAD2CF),
    secondary = Color(0xFFC58AF9),
    onSecondary = Color(0xFF2D0B4E),
    tertiary = Color(0xFF81C995),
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
    primary = RedDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFAD2CF),
    onPrimaryContainer = Color(0xFF410E0B),
    secondary = Color(0xFF8430CE),
    tertiary = Color(0xFF188038),
    background = Color(0xFFFAFAF7),
    surface = Color(0xFFFAFAF7),
)

@Composable
fun MailVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
