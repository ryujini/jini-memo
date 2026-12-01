package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InkTest {

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float) = InkStroke(
        points = listOf(InkPoint(x1, y1), InkPoint(x2, y2), InkPoint(x2, y2)),
        color = Ink.DEFAULT_COLOR,
        width = 3f,
    )

    @Test
    fun `그린 획을 저장했다가 그대로 읽는다`() {
        val strokes = listOf(
            InkStroke(points = listOf(InkPoint(1.5f, 2.25f), InkPoint(10f, 20f)), color = 0xFF112233.toInt(), width = 4f),
            InkStroke(points = listOf(InkPoint(3f, 4f), InkPoint(5f, 6f)), color = Ink.HIGHLIGHTER_COLOR, width = 14f, highlighter = true),
        )

        val decoded = Ink.decode(Ink.encode(strokes))

        assertEquals(2, decoded.size)
        assertEquals(1.5f, decoded[0].points[0].x, 0.001f)
        assertEquals(2.3f, decoded[0].points[0].y, 0.101f)
        assertEquals(0xFF112233.toInt(), decoded[0].color)
        assertTrue(decoded[1].highlighter)
        assertEquals(14f, decoded[1].width, 0.01f)
    }

    @Test
    fun `점이 하나뿐인 획은 저장하지 않는다`() {
        val strokes = listOf(InkStroke(points = listOf(InkPoint(1f, 1f)), color = 0, width = 3f))

        assertEquals("", Ink.encode(strokes))
        assertTrue(Ink.decode(Ink.encode(strokes)).isEmpty())
    }

    @Test
    fun `손글씨가 없는 예전 메모와 깨진 값은 빈 목록`() {
        assertFalse(Ink.hasStrokes(""))
        assertFalse(Ink.hasStrokes("not json"))
        assertTrue(Ink.decode("{]").isEmpty())
    }

    @Test
    fun `올가미 안에 있는 획만 고른다`() {
        val inside = line(10f, 10f, 20f, 20f)
        val outside = line(100f, 100f, 120f, 120f)
        val lasso = listOf(
            InkPoint(0f, 0f), InkPoint(40f, 0f), InkPoint(40f, 40f), InkPoint(0f, 40f),
        )

        val selected = Ink.selected(listOf(inside, outside), lasso)

        assertEquals(setOf(0), selected)
    }

    @Test
    fun `점의 절반 이상이 올가미 안에 있어야 고른다`() {
        // 점 4개 중 1개만 올가미 안에 있는 획
        val stroke = InkStroke(
            points = listOf(InkPoint(5f, 5f), InkPoint(90f, 90f), InkPoint(95f, 95f), InkPoint(99f, 99f)),
            color = Ink.DEFAULT_COLOR,
            width = 3f,
        )
        val lasso = listOf(InkPoint(0f, 0f), InkPoint(20f, 0f), InkPoint(20f, 20f), InkPoint(0f, 20f))

        assertTrue(Ink.selected(listOf(stroke), lasso).isEmpty())
    }

    @Test
    fun `점이 세 개보다 적은 올가미는 아무것도 고르지 않는다`() {
        val stroke = line(1f, 1f, 2f, 2f)
        assertTrue(Ink.selected(listOf(stroke), listOf(InkPoint(0f, 0f), InkPoint(5f, 5f))).isEmpty())
    }

    @Test
    fun `지우개는 반경 안을 지나간 획을 지운다`() {
        val near = line(10f, 10f, 12f, 12f)
        val far = line(80f, 80f, 90f, 90f)

        assertEquals(setOf(0), Ink.erased(listOf(near, far), 11f, 11f, 6f))
        assertTrue(Ink.erased(listOf(near, far), 50f, 50f, 4f).isEmpty())
    }

    @Test
    fun `영역 계산과 안쪽 판정`() {
        val polygon = listOf(InkPoint(0f, 0f), InkPoint(10f, 0f), InkPoint(10f, 10f), InkPoint(0f, 10f))

        assertTrue(Ink.containsPoint(polygon, InkPoint(5f, 5f)))
        assertFalse(Ink.containsPoint(polygon, InkPoint(15f, 5f)))

        val bounds = Ink.boundsOf(listOf(line(10f, 20f, 30f, 40f)), setOf(0))
        assertEquals(10f, bounds!!.left, 0.001f)
        assertEquals(40f, bounds.bottom, 0.001f)
    }

    @Test
    fun `다크 모드에서는 어두운 기본 잉크를 밝게 바꿔 그린다`() {
        val light = Ink.displayColor(Ink.DEFAULT_COLOR, darkBackground = true)

        assertTrue(light != Ink.DEFAULT_COLOR)
        // 배경에 묻히지 않게 충분히 밝아야 합니다.
        assertTrue(Ink.luminance(light) > 0.6f)
        // 밝은 바탕에서는 저장된 색 그대로.
        assertEquals(Ink.DEFAULT_COLOR, Ink.displayColor(Ink.DEFAULT_COLOR, darkBackground = false))
    }

    @Test
    fun `다크 모드에서도 형광펜 색과 밝은 잉크는 그대로 쓴다`() {
        assertEquals(Ink.HIGHLIGHTER_COLOR, Ink.displayColor(Ink.HIGHLIGHTER_COLOR, darkBackground = true))

        val white = 0xFFFFFFFF.toInt()
        assertEquals(white, Ink.displayColor(white, darkBackground = true))
    }

    @Test
    fun `어두운 파란 잉크도 다크 모드에서 밝게 보인다`() {
        val blue = 0xFF1A4FBF.toInt()

        val shown = Ink.displayColor(blue, darkBackground = true)

        assertTrue(Ink.luminance(shown) > 0.6f)
        assertTrue(Ink.luminance(blue) < 0.4f)
    }

    @Test
    fun `손글씨 칸 밖으로 나간 좌표는 칸 안으로 당긴다`() {
        val inside = Ink.clampPoint(x = 40f, y = 30f, width = 100f, height = 80f)
        assertEquals(40f, inside.x, 0.001f)
        assertEquals(30f, inside.y, 0.001f)

        val outside = Ink.clampPoint(x = -12f, y = 900f, width = 100f, height = 80f)
        assertEquals(0f, outside.x, 0.001f)
        assertEquals(80f, outside.y, 0.001f)
    }

    @Test
    fun `칸 크기를 모르면 0 으로 맞춘다`() {
        val point = Ink.clampPoint(x = 5f, y = 5f, width = 0f, height = 0f)

        assertEquals(0f, point.x, 0.001f)
        assertEquals(0f, point.y, 0.001f)
    }
}
