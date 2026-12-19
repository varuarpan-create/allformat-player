package com.allformat.player.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PurpleAccent = Color(0xFF7C4DFF)
private val PurpleAccentDark = Color(0xFFB388FF)

private val DarkColors = darkColorScheme(
    primary = PurpleAccentDark,
    onPrimary = Color.Black,
    secondary = Color(0xFF03DAC6),
    background = Color(0xFF0B0B0F),
    onBackground = Color(0xFFECE6F0),
    surface = Color(0xFF141419),
    onSurface = Color(0xFFECE6F0),
    surfaceVariant = Color(0xFF1E1E26),
    onSurfaceVariant = Color(0xFFCAC4D0)
)

private val LightColors = lightColorScheme(
    primary = PurpleAccent,
    onPrimary = Color.White,
    secondary = Color(0xFF00897B),
    background = Color(0xFFFDFBFF),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F)
)

@Composable
fun XPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
