package com.jinisoft.jinimemo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 종이 느낌의 밝은 색. */
private val LightColors = lightColorScheme(
    primary = Color(0xFF6D4C41),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF2E2D2),
    onPrimaryContainer = Color(0xFF2A1C13),
    secondary = Color(0xFF7D6A5C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEADFD3),
    onSecondaryContainer = Color(0xFF2A1C13),
    background = Color(0xFFF7F4EE),
    onBackground = Color(0xFF201B17),
    surface = Color(0xFFFFFBF5),
    onSurface = Color(0xFF201B17),
    surfaceVariant = Color(0xFFF0E6D9),
    onSurfaceVariant = Color(0xFF5C5045),
    outline = Color(0xFFBEB0A2),
    outlineVariant = Color(0xFFE2D6C8),
)

/** 어두운 화면용. */
private val DarkColors = darkColorScheme(
    primary = Color(0xFFE3C4A8),
    onPrimary = Color(0xFF402A1E),
    primaryContainer = Color(0xFF573C2C),
    onPrimaryContainer = Color(0xFFF6E3D1),
    secondary = Color(0xFFD5C2B0),
    onSecondary = Color(0xFF3A2B20),
    secondaryContainer = Color(0xFF51423A),
    onSecondaryContainer = Color(0xFFF2E0D0),
    background = Color(0xFF171310),
    onBackground = Color(0xFFEDE2D8),
    surface = Color(0xFF1E1915),
    onSurface = Color(0xFFEDE2D8),
    surfaceVariant = Color(0xFF4B4038),
    onSurfaceVariant = Color(0xFFD3C4B6),
    outline = Color(0xFF9C8F83),
    outlineVariant = Color(0xFF4B4038),
)

@Composable
fun JiniMemoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
