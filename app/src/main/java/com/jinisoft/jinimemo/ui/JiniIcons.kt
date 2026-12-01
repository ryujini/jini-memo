package com.jinisoft.jinimemo.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 앱에서 쓰는 벡터 아이콘 (v1.1.4, 요구사항 2).
 *
 * 손글씨 도구 막대에 컬러 이모지(✏️·🖍️·⭕·🧽·↩️)와 단색 아이콘이 뒤섞여 있던 것을
 * **한 가지 선(stroke) 굵기·모양으로 그린 라인 아이콘**으로 맞춥니다. 모두 24x24 상자에
 * 같은 1.7 굵기·둥근 끝으로 그려, 어떤 크기로 줄여도 같은 인상으로 보입니다.
 *
 * 상단 앱바의 🔊 스피커 이모지도 앱바의 다른 아이콘(채워진 모양)에 맞춰 [VolumeUp]·[Stop]
 * 으로 바꿉니다.
 *
 * 아이콘은 material-icons-extended 를 더 들이지 않고 여기서 직접 그립니다(APK 크기 유지).
 */
object JiniIcons {

    /** 손글씨 도구 막대 — 펜. */
    val Pen: ImageVector by lazy { lineIcon("JiniMemo.Pen") { penPath() } }

    /** 손글씨 도구 막대 — 형광펜. */
    val Highlighter: ImageVector by lazy { lineIcon("JiniMemo.Highlighter") { highlighterPath() } }

    /** 손글씨 도구 막대 — 올가미. */
    val Lasso: ImageVector by lazy { lineIcon("JiniMemo.Lasso") { lassoPath() } }

    /** 손글씨 도구 막대 — 지우개. */
    val Eraser: ImageVector by lazy { lineIcon("JiniMemo.Eraser") { eraserPath() } }

    /** 손글씨 도구 막대 — 되돌리기. */
    val Undo: ImageVector by lazy { lineIcon("JiniMemo.Undo") { undoPath() } }

    /** 손글씨 도구 막대 — 전체 지우기(휴지통). */
    val ClearAll: ImageVector by lazy { lineIcon("JiniMemo.ClearAll") { trashPath() } }

    /**
     * 상단 앱바 — 본문 읽어 주기. 앱바의 다른 아이콘(Material Filled)과 어울리게 채운 모양에
     * 소리 물결만 선으로 그렸습니다.
     */
    val VolumeUp: ImageVector by lazy { volumeIcon(stopped = false) }

    /** 상단 앱바 — 읽어 주기 멈춤. */
    val Stop: ImageVector by lazy { volumeIcon(stopped = true) }

    /** 음성 메모 — 재생 중 표시(일시정지 단추). */
    val Pause: ImageVector by lazy {
        ImageVector.Builder(
            name = "JiniMemo.Pause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(fill = SolidColor(Color.Black)) {
            moveTo(7.0f, 5.0f)
            lineTo(10.2f, 5.0f)
            lineTo(10.2f, 19.0f)
            lineTo(7.0f, 19.0f)
            close()
            moveTo(13.8f, 5.0f)
            lineTo(17.0f, 5.0f)
            lineTo(17.0f, 19.0f)
            lineTo(13.8f, 19.0f)
            close()
        }.build()
    }

    // -- 그리기 ------------------------------------------------------------

    /** 같은 굵기·둥근 끝으로 그린 라인 아이콘. [Icon] 이 색을 입혀 줍니다. */
    private fun lineIcon(name: String, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = STROKE,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) { draw() }.build()

    /** 채운 부분 + 선 부분을 함께 쓰는 아이콘(앱바용). */
    private fun volumeIcon(stopped: Boolean): ImageVector {
        val builder = ImageVector.Builder(
            name = if (stopped) "JiniMemo.Stop" else "JiniMemo.VolumeUp",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
        if (stopped) {
            // 읽는 중이면 정지(■) — 앱바의 다른 채운 아이콘과 같은 모양으로.
            builder.path(fill = SolidColor(Color.Black)) {
                moveTo(6.6f, 6.6f)
                lineTo(17.4f, 6.6f)
                lineTo(17.4f, 17.4f)
                lineTo(6.6f, 17.4f)
                close()
            }
        } else {
            builder.path(fill = SolidColor(Color.Black)) {
                // 스피커 몸통(채움)
                moveTo(3.4f, 9.2f)
                lineTo(7.0f, 9.2f)
                lineTo(11.6f, 4.6f)
                lineTo(11.6f, 19.4f)
                lineTo(7.0f, 14.8f)
                lineTo(3.4f, 14.8f)
                close()
            }
            builder.path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 소리 물결 두 줄
                moveTo(14.2f, 9.0f)
                curveTo(15.6f, 10.4f, 15.6f, 13.6f, 14.2f, 15.0f)
                moveTo(17.0f, 6.4f)
                curveTo(19.6f, 9.2f, 19.6f, 14.8f, 17.0f, 17.6f)
            }
        }
        return builder.build()
    }

    /** 펜: 아래 왼쪽 촉에서 위 오른쪽으로 뻗은 연필 모양. */
    private fun PathBuilder.penPath() {
        moveTo(4.2f, 19.8f)
        lineTo(5.4f, 15.3f)
        lineTo(16.9f, 3.8f)
        quadTo(19.2f, 4.8f, 20.2f, 7.1f)
        lineTo(8.7f, 18.6f)
        close()
        // 촉 경계선
        moveTo(5.4f, 15.3f)
        lineTo(8.7f, 18.6f)
    }

    /** 형광펜: 굵은 펜 몸통 + 비스듬한 촉 + 아래 형광 줄. */
    private fun PathBuilder.highlighterPath() {
        moveTo(8.6f, 2.8f)
        lineTo(15.4f, 2.8f)
        lineTo(15.4f, 12.6f)
        lineTo(14.2f, 17.2f)
        lineTo(9.8f, 17.2f)
        lineTo(8.6f, 12.6f)
        close()
        // 칠한 자국
        moveTo(5.0f, 20.6f)
        lineTo(19.0f, 20.6f)
    }

    /** 올가미: 둥근 고리와 늘어진 줄. */
    private fun PathBuilder.lassoPath() {
        moveTo(4.4f, 9.8f)
        curveTo(4.4f, 6.4f, 7.8f, 3.6f, 12.0f, 3.6f)
        curveTo(16.2f, 3.6f, 19.6f, 6.4f, 19.6f, 9.8f)
        curveTo(19.6f, 13.2f, 16.2f, 16.0f, 12.0f, 16.0f)
        curveTo(7.8f, 16.0f, 4.4f, 13.2f, 4.4f, 9.8f)
        close()
        // 줄
        moveTo(12.6f, 15.9f)
        curveTo(13.4f, 17.6f, 15.4f, 17.8f, 15.2f, 20.2f)
    }

    /** 지우개: 비스듬히 놓인 지우개와 가운데 경계선. */
    private fun PathBuilder.eraserPath() {
        moveTo(14.6f, 3.6f)
        lineTo(20.4f, 9.4f)
        lineTo(12.0f, 17.8f)
        lineTo(6.2f, 12.0f)
        close()
        moveTo(10.4f, 7.8f)
        lineTo(16.2f, 13.6f)
    }

    /** 되돌리기: 왼쪽 화살표와 아래로 감기는 줄. */
    private fun PathBuilder.undoPath() {
        moveTo(8.4f, 3.8f)
        lineTo(4.2f, 8.0f)
        lineTo(8.4f, 12.2f)
        moveTo(4.2f, 8.0f)
        lineTo(12.6f, 8.0f)
        curveTo(16.8f, 8.0f, 20.0f, 11.2f, 20.0f, 15.4f)
        lineTo(20.0f, 19.6f)
    }

    /** 전체 지우기: 휴지통(뚜껑·손잡이·몸통·세로줄). */
    private fun PathBuilder.trashPath() {
        moveTo(3.8f, 6.6f)
        lineTo(20.2f, 6.6f)
        moveTo(9.2f, 6.6f)
        lineTo(9.2f, 4.0f)
        lineTo(14.8f, 4.0f)
        lineTo(14.8f, 6.6f)
        moveTo(5.9f, 6.6f)
        lineTo(6.9f, 20.2f)
        lineTo(17.1f, 20.2f)
        lineTo(18.1f, 6.6f)
        moveTo(10.2f, 10.2f)
        lineTo(10.5f, 16.9f)
        moveTo(13.8f, 10.2f)
        lineTo(13.5f, 16.9f)
    }

    /** 모든 라인 아이콘의 같은 선 굵기(24x24 기준). */
    private const val STROKE = 1.7f
}
