package com.jinisoft.jinimemo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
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
 * 다크 모드에서는 어두운 잉크를 밝게 그려 배경에 묻히지 않게 합니다.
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
    val darkPaper = paper.luminance() < 0.45f

    val boxShape = RoundedCornerShape(14.dp)

    Canvas(
        modifier
            .fillMaxSize()
            // 손글씨 칸 밖으로 선이 삐져나가지 않게 칸 모양대로 잘라 냅니다.
            .clip(boxShape)
            .clipToBounds()
            .background(paper)
            .border(1.dp, lineColor, boxShape)
            .pointerInput(tool, color, width) {
                // 손가락이 칸 밖으로 나가도 좌표를 칸 안으로 당겨 그립니다.
                fun clampToCanvas(position: Offset): Offset {
                    val widthDp = if (size.width > 0) size.width / density.density else 0f
                    val heightDp = if (size.height > 0) size.height / density.density else 0f
                    val point = Ink.clampPoint(
                        x = position.x / density.density,
                        y = position.y / density.density,
                        width = widthDp,
                        height = heightDp,
                    )
                    return Offset(point.x * density.density, point.y * density.density)
                }

                detectDragGestures(
                    onDragStart = { start ->
                        val point = clampToCanvas(start)
                        erased = emptySet()
                        when (tool) {
                            InkTool.LASSO -> {
                                lassoPoints = listOf(point)
                                livePoints = emptyList()
                            }
                            InkTool.ERASER -> {
                                eraserAt = point
                                livePoints = emptyList()
                            }
                            else -> {
                                livePoints = listOf(point)
                                lassoPoints = emptyList()
                            }
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val point = clampToCanvas(change.position)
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
            drawStroke(stroke, density.density, darkPaper = darkPaper)
        }

        if (livePoints.size >= 2) {
            val live = InkStroke(
                points = livePoints.map { InkPoint(it.x / density.density, it.y / density.density) },
                color = color,
                width = width,
                highlighter = tool == InkTool.HIGHLIGHTER,
            )
            drawStroke(live, density.density, darkPaper = darkPaper)
        }

        lassoPoints.toList().takeIf { it.size >= 2 }?.let { points ->
            // 손가락이 지나간 궤적을 점선(......)으로 그대로 보여 줍니다.
            // 원으로 닫거나 안을 칠하지 않아, 그린 모양이 그대로 보입니다.
            val path = Path()
            points.forEachIndexed { index, point ->
                if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            drawPath(
                path = path,
                color = lassoColor,
                style = Stroke(
                    width = 2.5f * density.density,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 6f * density.density)),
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
    darkPaper: Boolean = false,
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

    // 다크 모드에서는 어두운 잉크가 배경에 묻히므로 밝은 잉크로 바꿔 그립니다.
    val base = Color(Ink.displayColor(stroke.color, darkPaper))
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

/**
 * 손글씨 도구 막대. 펜 색·굵기, 형광펜, 올가미, 지우개, 되돌리기, 전체 지우기.
 * 올가미로 고른 획이 있으면 위에 선택 바(선택 해제 · 텍스트로 변환)가 함께 뜹니다.
 */
@Composable
fun InkToolbar(
    tool: InkTool,
    color: Int,
    width: Float,
    hasStrokes: Boolean,
    hasSelection: Boolean,
    selectedCount: Int,
    busy: Boolean,
    onTool: (InkTool) -> Unit,
    onColor: (Int) -> Unit,
    onWidth: (Float) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onConvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
) {
    val darkPaper = MaterialTheme.colorScheme.surface.luminance() < 0.45f

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (hasSelection) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        if (selectedCount > 0) "손글씨 ${selectedCount}개 선택" else "손글씨 선택",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onClearSelection,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("선택 해제", fontSize = 12.sp)
                    }
                    FilledTonalButton(
                        onClick = onConvertSelection,
                        enabled = !busy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(if (busy) "읽는 중…" else "텍스트로 변환", fontSize = 12.sp)
                    }
                }
            }
        }

        // 6개 버튼을 같은 칸 너비·같은 높이로 나란히 둡니다(아이콘 위, 한 줄 글자 아래).
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ToolButton(JiniIcons.Pen, "펜", tool == InkTool.PEN, Modifier.weight(1f)) { onTool(InkTool.PEN) }
            ToolButton(JiniIcons.Highlighter, "형광펜", tool == InkTool.HIGHLIGHTER, Modifier.weight(1f)) {
                onTool(InkTool.HIGHLIGHTER)
            }
            ToolButton(JiniIcons.Lasso, "올가미", tool == InkTool.LASSO, Modifier.weight(1f)) { onTool(InkTool.LASSO) }
            ToolButton(JiniIcons.Eraser, "지우개", tool == InkTool.ERASER, Modifier.weight(1f)) { onTool(InkTool.ERASER) }
            ToolButton(JiniIcons.Undo, "되돌리기", false, Modifier.weight(1f), enabled = hasStrokes) { onUndo() }
            ToolButton(JiniIcons.ClearAll, "전체 지우기", false, Modifier.weight(1f), enabled = hasStrokes) { onClear() }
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
                // 다크 모드에서는 종이에 그려질 색(밝게 보정한 색)으로 미리 보여 줍니다.
                fun swatch(ink: Int) = Color(Ink.displayColor(ink, darkPaper))
                ColorDot(swatch(inkBrown), color == inkBrown) { onColor(inkBrown) }
                ColorDot(swatch(inkBlue), color == inkBlue) { onColor(inkBlue) }
                ColorDot(swatch(inkRed), color == inkRed) { onColor(inkRed) }
                ColorDot(swatch(inkGreen), color == inkGreen) { onColor(inkGreen) }
                ColorDot(Color(Ink.HIGHLIGHTER_COLOR), color == Ink.HIGHLIGHTER_COLOR) { onColor(Ink.HIGHLIGHTER_COLOR) }
                Spacer(Modifier.weight(1f))
                WidthDot(2f, width) { onWidth(2f) }
                WidthDot(3.5f, width) { onWidth(3.5f) }
                WidthDot(6f, width) { onWidth(6f) }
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

/**
 * 도구 버튼 하나. 여섯 개가 모두 같은 모양이 되도록 여기 한 곳에서 그립니다.
 *
 * - 위: 라인 아이콘 21dp(모두 같은 굵기·모양)
 * - 아래: 한 줄 글자 10sp(줄바꿈 없이)
 * - 선택된 도구만 둥근 하이라이트, 쓸 수 없는 도구는 흐리게
 */
@Composable
private fun ToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val content = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.38f)
        active -> colors.onPrimaryContainer
        else -> colors.onSurfaceVariant
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) colors.primaryContainer else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 2.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            // 기기 글자 크기를 키운 폰에서도 '전체 지우기'가 잘리지 않게 조금 작게 잡습니다.
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            maxLines = 1,
            softWrap = false,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = content,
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
