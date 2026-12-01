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

/** 다크 테마. 어두운 바탕에서도 글자·카드가 또렷하게 보이도록 대비를 맞췄습니다. */
private val DarkColors = darkColorScheme(
    primary = Color(0xFFE3C4A8),
    onPrimary = Color(0xFF3B2618),
    primaryContainer = Color(0xFF5C4030),
    onPrimaryContainer = Color(0xFFF8E7D5),
    secondary = Color(0xFFD8C3B0),
    onSecondary = Color(0xFF3A2B20),
    secondaryContainer = Color(0xFF4C3E35),
    onSecondaryContainer = Color(0xFFF6E7D8),
    background = Color(0xFF12100E),
    onBackground = Color(0xFFF1E7DD),
    surface = Color(0xFF1B1815),
    onSurface = Color(0xFFF1E7DD),
    // 카드·입력 칸이 배경과 구분되도록 배경보다 두 단계 밝은 갈색 회색
    surfaceVariant = Color(0xFF332D27),
    onSurfaceVariant = Color(0xFFD6C8BA),
    surfaceContainer = Color(0xFF1B1815),
    surfaceContainerHigh = Color(0xFF262119),
    surfaceContainerHighest = Color(0xFF332D27),
    outline = Color(0xFF9A8C7F),
    outlineVariant = Color(0xFF443C34),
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
