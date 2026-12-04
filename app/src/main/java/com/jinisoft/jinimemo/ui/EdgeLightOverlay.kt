package com.jinisoft.jinimemo.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jinisoft.jinimemo.nearby.NearbyEngine
import com.jinisoft.jinimemo.nearby.NearbyPhase
import com.jinisoft.jinimemo.nearby.NearbyRole
import com.jinisoft.jinimemo.nearby.NearbyUi
import kotlinx.coroutines.delay

/**
 * 화면 가장자리 불빛(Edge Lighting, v1.2.0).
 *
 * - 보내는 쪽: 빨강·파랑·초록·보라가 진행률에 따라 이어지며 가장자리를 돌고,
 *   다 보내면 가운데로 빛이 모이며 사라집니다. 실패하면 빨간색으로 경고합니다.
 * - 받는 쪽: 순백색 빛이 가장자리에서 번지고, 진행률에 따라 밝아지며,
 *   다 받으면 가운데로 모이면서 받은 메모가 열립니다.
 *
 * 상태 표시줄·화면 비율과 상관없이 화면 크기를 그대로 써서 가장자리에 붙입니다.
 */
@Composable
fun EdgeLightOverlay(state: NearbyUi, modifier: Modifier = Modifier) {
    if (state.phase == NearbyPhase.IDLE) return

    // 끝난 뒤 잠시 보여 주고 스스로 지웁니다.
    LaunchedEffect(state.seq) {
        if (state.phase == NearbyPhase.DONE || state.phase == NearbyPhase.FAILED) {
            delay(2600L)
            if (NearbyEngine.state.value.seq == state.seq) NearbyEngine.reset()
        }
    }

    val transition = rememberInfiniteTransition(label = "edge")
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    val shimmer by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer",
    )

    val senderColors = listOf(
        Color(0xFFFF2D55),
        Color(0xFF2D7DFF),
        Color(0xFF2DFF8B),
        Color(0xFFA855F7),
    )
    val isReceiver = state.role == NearbyRole.RECEIVER
    val failed = state.phase == NearbyPhase.FAILED
    val done = state.phase == NearbyPhase.DONE

    val tint = when {
        failed -> Color(0xFFFF3B30)
        isReceiver -> Color.White
        else -> senderColor(senderColors, state.progress)
    }

    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val edge = 22.dp.toPx()
            val glow = when {
                failed -> pulse
                isReceiver -> 0.35f + 0.5f * state.progress
                else -> 0.5f + 0.5f * pulse
            }

            // 바탕 테두리: 아주 옅게 늘 깔아 둡니다.
            drawEdgeRect(width, height, edge, tint.copy(alpha = 0.10f * glow), 1f)

            // 진행률만큼 밝게 채운 테두리.
            if (state.progress > 0.001f || done) {
                val fraction = if (done) 1f else state.progress
                drawProgressEdge(width, height, edge, fraction, tint, glow, isReceiver)
                // 빛이 도는 머리(가장 밝은 점).
                if (!done) {
                    val head = pointOnEdge(width, height, fraction)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(tint.copy(alpha = 0.85f * glow), Color.Transparent),
                            center = head,
                            radius = edge * 3.2f,
                        ),
                        radius = edge * 3.2f,
                        center = head,
                    )
                    drawCircle(color = tint.copy(alpha = glow), radius = edge * 0.45f, center = head)
                }
            }

            // 흐르는 빛(가장자리를 따라 옅게 지나가는 띠).
            if (!done && !failed) {
                val head = pointOnEdge(width, height, (shimmer + state.progress) % 1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tint.copy(alpha = 0.20f), Color.Transparent),
                        center = head,
                        radius = edge * 4f,
                    ),
                    radius = edge * 4f,
                    center = head,
                )
            }

            // 완료: 가운데로 빛이 모입니다.
            if (done) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tint.copy(alpha = 0.32f), tint.copy(alpha = 0.06f), Color.Transparent),
                        center = Offset(width / 2f, height / 2f),
                        radius = minOf(width, height) * 0.62f,
                    ),
                    radius = minOf(width, height) * 0.62f,
                    center = Offset(width / 2f, height / 2f),
                )
            }

            // 실패: 가장자리가 붉게 깜빡입니다.
            if (failed) {
                drawEdgeRect(width, height, edge * 1.4f, Color(0xFFFF3B30).copy(alpha = 0.5f * pulse), 1.4f)
            }
        }

        // 진행 문구.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 72.dp)
                .background(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(18.dp),
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = when {
                    failed -> "전송 실패"
                    done && isReceiver -> "메모를 받았습니다"
                    done -> "메모를 보냈습니다"
                    isReceiver -> "메모를 받는 중"
                    else -> "메모를 보내는 중"
                },
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (state.title.isNotBlank() && !isReceiver) {
                Text(
                    text = state.title,
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
            if (state.message.isNotBlank()) {
                Text(
                    text = state.message,
                    color = Color.White.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                )
            }
            if (state.phase == NearbyPhase.TRANSFERRING || done) {
                Text(
                    text = "${(state.progress * 100).toInt()}%",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

// -- 그리기 도우미 ---------------------------------------------------------

private fun senderColor(colors: List<Color>, progress: Float): Color {
    if (colors.isEmpty()) return Color.White
    val scaled = progress.coerceIn(0f, 1f) * (colors.size - 1)
    val index = scaled.toInt().coerceIn(0, colors.size - 2)
    return lerp(colors[index], colors[index + 1], scaled - index)
}

private fun DrawScope.drawEdgeRect(width: Float, height: Float, edge: Float, color: Color, scale: Float) {
    val thickness = edge * 0.55f * scale
    drawRect(
        color = color,
        topLeft = Offset(thickness / 2f, thickness / 2f),
        size = Size(width - thickness, height - thickness),
        style = Stroke(width = thickness),
    )
}

/** 가장자리 둘레를 [fraction] 만큼 밝게 칠합니다. */
private fun DrawScope.drawProgressEdge(
    width: Float,
    height: Float,
    edge: Float,
    fraction: Float,
    color: Color,
    glow: Float,
    isReceiver: Boolean,
) {
    val path = edgePath(width, height, fraction)
    val thickness = edge * 0.5f
    // 바깥쪽 옅은 번짐 → 안쪽 밝은 선.
    val layers = if (isReceiver) 4 else 3
    for (layer in 0 until layers) {
        val spread = thickness * (1f + layer * 0.9f)
        val alpha = (if (isReceiver) 0.14f else 0.16f) * glow / (layer + 1)
        drawPath(
            path = path,
            color = color.copy(alpha = alpha.coerceIn(0f, 1f)),
            style = Stroke(width = spread),
        )
    }
    drawPath(
        path = path,
        color = color.copy(alpha = (if (isReceiver) 0.95f else 0.85f) * glow),
        style = Stroke(width = thickness * 0.45f),
    )
}

/** 왼쪽 위에서 시계 방향으로 [fraction] 만큼 간 선. */
private fun edgePath(width: Float, height: Float, fraction: Float): Path {
    val path = Path()
    val total = 2f * (width + height)
    var left = total * fraction.coerceIn(0f, 1f)
    path.moveTo(0f, 0f)
    val steps = listOf(
        Offset(width, 0f),
        Offset(width, height),
        Offset(0f, height),
        Offset(0f, 0f),
    )
    var cursor = Offset(0f, 0f)
    for (next in steps) {
        if (left <= 0f) break
        val length = kotlin.math.hypot(next.x - cursor.x, next.y - cursor.y)
        if (left >= length) {
            path.lineTo(next.x, next.y)
            left -= length
            cursor = next
        } else {
            val t = left / length
            path.lineTo(cursor.x + (next.x - cursor.x) * t, cursor.y + (next.y - cursor.y) * t)
            left = 0f
        }
    }
    return path
}

/** 둘레에서 [fraction] 위치의 점. */
private fun pointOnEdge(width: Float, height: Float, fraction: Float): Offset {
    val total = 2f * (width + height)
    var left = total * fraction.coerceIn(0f, 1f)
    val steps = listOf(
        Offset(width, 0f),
        Offset(width, height),
        Offset(0f, height),
        Offset(0f, 0f),
    )
    var cursor = Offset(0f, 0f)
    for (next in steps) {
        val length = kotlin.math.hypot(next.x - cursor.x, next.y - cursor.y)
        if (left <= length) {
            val t = if (length <= 0f) 0f else left / length
            return Offset(cursor.x + (next.x - cursor.x) * t, cursor.y + (next.y - cursor.y) * t)
        }
        left -= length
        cursor = next
    }
    return Offset(0f, 0f)
}
