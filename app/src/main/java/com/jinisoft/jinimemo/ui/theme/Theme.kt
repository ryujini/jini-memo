package com.jinisoft.jinimemo.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jinisoft.jinimemo.settings.ThemeMode

/** 기본 테마(밝은 화면) 색. */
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

/** 다크 테마. */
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

/** 종이 테마: 따뜻한 미색 종이, 갈색 잉크. */
private val PaperColors = lightColorScheme(
    primary = Color(0xFF8A5A2B),
    onPrimary = Color(0xFFFFF8EC),
    primaryContainer = Color(0xFFEFD9B4),
    onPrimaryContainer = Color(0xFF3A2410),
    secondary = Color(0xFF8C6B4F),
    onSecondary = Color(0xFFFFF8EC),
    secondaryContainer = Color(0xFFEAD9C2),
    onSecondaryContainer = Color(0xFF33200F),
    background = Color(0xFFF6EBD3),
    onBackground = Color(0xFF3B2C1C),
    surface = Color(0xFFFFF6E3),
    onSurface = Color(0xFF3B2C1C),
    surfaceVariant = Color(0xFFEFE0C6),
    onSurfaceVariant = Color(0xFF6B573F),
    outline = Color(0xFFC3AB88),
    outlineVariant = Color(0xFFE3D2B4),
)

@Composable
fun JiniMemoTheme(
    mode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit,
) {
    val colors = when (mode) {
        ThemeMode.LIGHT -> LightColors
        ThemeMode.DARK -> DarkColors
        ThemeMode.PAPER -> PaperColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** 종이 테마에서 배경 위에 옅은 줄을 그립니다(공책처럼). */
@Composable
fun PaperTexture(modifier: Modifier = Modifier) {
    val rule = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.055f)
    val marginColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
    Canvas(modifier.fillMaxSize()) {
        val step = 30.dp.toPx()
        var y = step
        while (y < size.height) {
            drawLine(color = rule, start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = 1f)
            y += step
        }
        // 왼쪽 여백 선
        val margin = 34.dp.toPx()
        drawLine(
            color = marginColor,
            start = Offset(margin, 0f),
            end = Offset(margin, size.height),
            strokeWidth = 1.5f,
        )
    }
}
