package com.jinisoft.jinimemo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinisoft.jinimemo.data.Ink
import com.jinisoft.jinimemo.data.InkPoint
import com.jinisoft.jinimemo.data.InkStroke
import kotlin.math.abs
import kotlin.math.max

/**
 * 손글씨 판. 펜·형광펜·지우개·올가미를 손가락으로 씁니다.
 *
 * 획은 화면 크기와 상관없이 dp 좌표로 저장해, 다른 폰에서 열어도 같은 자리에 그려집니다.
 * 올가미로 감싼 획은 [selected] 로 표시되고, [onLasso] 로 선택 결과를 알려 줍니다.
 */
@Composable
fun HandwritingCanvas(
    strokes: List<InkStroke>,
    selected: Set<Int>,
    tool: InkTool,
    color: Int,
    width: Float,
    onStroke: (InkStroke) -> Unit,
    onErase: (Set<Int>) -> Unit,
    onLasso: (List<InkPoint>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val currentStrokes by rememberUpdatedState(strokes)
    var livePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var lassoPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var erased by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var eraserAt by remember { mutableStateOf<Offset?>(null) }

    val paper = MaterialTheme.colorScheme.surface
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val selectedGlow = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val lassoColor = MaterialTheme.colorScheme.primary

    Canvas(
        modifier
            .fillMaxSize()
            .background(paper)
            .border(1.dp, lineColor, RoundedCornerShape(14.dp))
            .pointerInput(tool, color, width) {
                detectDragGestures(
                    onDragStart = { start ->
                        erased = emptySet()
                        when (tool) {
                            InkTool.LASSO -> {
                                lassoPoints = listOf(start)
                                livePoints = emptyList()
                            }
                            InkTool.ERASER -> {
                                eraserAt = start
                                livePoints = emptyList()
                            }
                            else -> {
                                livePoints = listOf(start)
                                lassoPoints = emptyList()
                            }
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val point = change.position
                        when (tool) {
                            InkTool.LASSO -> lassoPoints = lassoPoints + point
                            InkTool.ERASER -> {
                                eraserAt = point
                                val x = point.x / density.density
                                val y = point.y / density.density
                                val hit = Ink.erased(currentStrokes, x, y, ERASER_RADIUS_DP)
                                if (hit.isNotEmpty()) {
                                    val merged = erased + hit
                                    if (merged.size != erased.size) {
                                        erased = merged
                                        onErase(merged)
                                    }
                                }
                            }
                            else -> livePoints = livePoints + point
                        }
                    },
                    onDragEnd = {
                        when (tool) {
                            InkTool.LASSO -> {
                                val polygon = lassoPoints.map { InkPoint(it.x / density.density, it.y / density.density) }
                                lassoPoints = emptyList()
                                if (polygon.size >= 3) onLasso(polygon)
                            }
                            InkTool.ERASER -> {
                                eraserAt = null
                                erased = emptySet()
                            }
                            else -> {
                                val points = livePoints.map { InkPoint(it.x / density.density, it.y / density.density) }
                                livePoints = emptyList()
                                if (points.size >= 2) {
                                    onStroke(
                                        InkStroke(
                                            points = points,
                                            color = color,
                                            width = width,
                                            highlighter = tool == InkTool.HIGHLIGHTER,
                                        )
                                    )
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        livePoints = emptyList()
                        lassoPoints = emptyList()
                        eraserAt = null
                        erased = emptySet()
                    },
                )
            }
    ) {
        strokes.forEachIndexed { index, stroke ->
            if (index in selected) {
                drawStroke(stroke, density.density, overrideColor = selectedGlow, extraWidth = 8f)
            }
            drawStroke(stroke, density.density)
        }

        if (livePoints.size >= 2) {
            val live = InkStroke(
                points = livePoints.map { InkPoint(it.x / density.density, it.y / density.density) },
                color = color,
                width = width,
                highlighter = tool == InkTool.HIGHLIGHTER,
            )
            drawStroke(live, density.density)
        }

        lassoPoints.toList().takeIf { it.size >= 2 }?.let { points ->
            val path = Path()
            points.forEachIndexed { index, point ->
                if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            path.close()
            drawPath(
                path = path,
                color = lassoColor.copy(alpha = 0.12f),
                style = androidx.compose.ui.graphics.drawscope.Fill,
            )
            drawPath(
                path = path,
                color = lassoColor,
                style = Stroke(
                    width = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
                ),
            )
        }

        eraserAt?.let { point ->
            drawCircle(
                color = lassoColor.copy(alpha = 0.18f),
                radius = ERASER_RADIUS_DP * density.density,
                center = point,
            )
        }
    }
}

private fun DrawScope.drawStroke(
    stroke: InkStroke,
    density: Float,
    overrideColor: Color? = null,
    extraWidth: Float = 0f,
) {
    if (stroke.points.size < 2) return
    val path = Path()
    var previousX = 0f
    var previousY = 0f
    stroke.points.forEachIndexed { index, point ->
        val x = point.x * density
        val y = point.y * density
        if (index == 0) {
            path.moveTo(x, y)
        } else {
            val midX = (previousX + x) / 2f
            val midY = (previousY + y) / 2f
            path.quadraticBezierTo(previousX, previousY, midX, midY)
        }
        previousX = x
        previousY = y
    }
    path.lineTo(previousX, previousY)

    val base = Color(stroke.color)
    val strokeColor = when {
        overrideColor != null -> overrideColor
        stroke.highlighter -> base.copy(alpha = 0.38f)
        else -> base
    }
    val strokeWidth = when {
        overrideColor != null -> stroke.width * density * (if (stroke.highlighter) 3.2f else 1.6f) + extraWidth
        stroke.highlighter -> stroke.width * density * 3.2f
        else -> stroke.width * density
    }
    drawPath(
        path = path,
        color = strokeColor,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

/** 손글씨 도구 막대. 펜 색·굵기, 올가미, 지우개, 되돌리기, 전체 지우기, 글자 읽기. */
@Composable
fun InkToolbar(
    tool: InkTool,
    color: Int,
    width: Float,
    hasStrokes: Boolean,
    hasSelection: Boolean,
    busy: Boolean,
    onTool: (InkTool) -> Unit,
    onColor: (Int) -> Unit,
    onWidth: (Float) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onReadAll: () -> Unit,
    onConvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (hasSelection) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "올가미로 고른 손글씨",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClearSelection) { Text("선택 해제") }
                    FilledTonalButton(onClick = onConvertSelection, enabled = !busy) {
                        Text(if (busy) "읽는 중…" else "텍스트로 변환")
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ToolChip("✏️", "펜", tool == InkTool.PEN) { onTool(InkTool.PEN) }
            ToolChip("🖍", "형광펜", tool == InkTool.HIGHLIGHTER) { onTool(InkTool.HIGHLIGHTER) }
            ToolChip("⭕", "올가미", tool == InkTool.LASSO) { onTool(InkTool.LASSO) }
            ToolChip("🧽", "지우개", tool == InkTool.ERASER) { onTool(InkTool.ERASER) }
            Spacer(Modifier.weight(1f))
            ToolChip("↩️", "되돌리기", false, enabled = hasStrokes) { onUndo() }
            TextButton(onClick = onClear, enabled = hasStrokes) { Text("전체 지우기") }
        }

        if (tool == InkTool.PEN || tool == InkTool.HIGHLIGHTER) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val inkBrown = 0xFF2A2118.toInt()
                val inkBlue = 0xFF1A4FBF.toInt()
                val inkRed = 0xFFB3261E.toInt()
                val inkGreen = 0xFF2E7D32.toInt()
                ColorDot(Color(inkBrown), color == inkBrown) { onColor(inkBrown) }
                ColorDot(Color(inkBlue), color == inkBlue) { onColor(inkBlue) }
                ColorDot(Color(inkRed), color == inkRed) { onColor(inkRed) }
                ColorDot(Color(inkGreen), color == inkGreen) { onColor(inkGreen) }
                ColorDot(Color(Ink.HIGHLIGHTER_COLOR), color == Ink.HIGHLIGHTER_COLOR) { onColor(Ink.HIGHLIGHTER_COLOR) }
                Spacer(Modifier.weight(1f))
                WidthDot(2f, width) { onWidth(2f) }
                WidthDot(3.5f, width) { onWidth(3.5f) }
                WidthDot(6f, width) { onWidth(6f) }
                if (tool == InkTool.PEN) {
                    TextButton(onClick = onReadAll, enabled = hasStrokes && !busy) {
                        Text(if (busy) "읽는 중…" else "글자로 읽기")
                    }
                }
            }
        } else if (tool == InkTool.LASSO) {
            Text(
                "손글씨를 손가락으로 둘러싸면 골라집니다. 고른 뒤 '텍스트로 변환'을 누르세요.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "지우개로 문지르면 그 획이 지워집니다.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ToolChip(
    emoji: String,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val background = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .background(background, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(emoji, fontSize = 20.sp)
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(26.dp)
            .background(color, CircleShape)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape,
            )
            .clickable(onClick = onClick)
    )
}

@Composable
private fun WidthDot(width: Float, current: Float, onClick: () -> Unit) {
    val selected = abs(width - current) < 0.01f
    Box(
        Modifier
            .size(28.dp)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(max(4f, width * 3f).dp)
                .background(MaterialTheme.colorScheme.onSurface, CircleShape)
        )
    }
}

/** 지우개가 한 번에 지우는 반경(dp). */
private const val ERASER_RADIUS_DP = 14f
