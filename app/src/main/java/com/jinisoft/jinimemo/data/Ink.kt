package com.jinisoft.jinimemo.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** 손글씨 한 점. 좌표는 화면 크기와 상관없이 dp 단위로 저장합니다. */
data class InkPoint(
    val x: Float,
    val y: Float,
)

/** 손으로 그은 획 하나. 색은 ARGB 값, 굵기는 dp. [highlighter] 면 형광펜입니다. */
data class InkStroke(
    val points: List<InkPoint>,
    val color: Int,
    val width: Float,
    val highlighter: Boolean = false,
) {
    val isDrawable: Boolean get() = points.size >= 2

    fun bounds(): InkBounds {
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (point in points) {
            left = min(left, point.x)
            top = min(top, point.y)
            right = max(right, point.x)
            bottom = max(bottom, point.y)
        }
        if (points.isEmpty()) return InkBounds(0f, 0f, 0f, 0f)
        return InkBounds(left, top, right, bottom)
    }
}

/** 획이 차지하는 네모 영역. */
data class InkBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun contains(x: Float, y: Float, padding: Float = 0f): Boolean =
        x >= left - padding && x <= right + padding && y >= top - padding && y <= bottom + padding
}

/**
 * 손글씨 획을 저장·불러오기 하고, 올가미·지우개가 어떤 획을 골랐는지 계산합니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 * 저장 형식(JSON)은 짧게 줄여 드라이브 파일이 너무 커지지 않게 합니다.
 *   {"v":1,"s":[{"c":-14540200,"w":3.0,"h":0,"p":[x1,y1,x2,y2,...]}]}
 */
object Ink {

    const val VERSION = 1
    const val DEFAULT_COLOR: Int = 0xFF2A2118.toInt()
    const val HIGHLIGHTER_COLOR: Int = 0xFFFFE066.toInt()
    const val DEFAULT_WIDTH_DP = 3f
    const val HIGHLIGHTER_WIDTH_DP = 14f

    /** 다크 모드에서 기본(어두운 갈색) 잉크 대신 보여 줄 밝은 잉크색. */
    const val DARK_INK_COLOR: Int = 0xFFF2E7DA.toInt()

    /**
     * 배경 밝기에 맞춰 화면에 그릴 잉크색.
     *
     * 저장된 색은 그대로 두고 그릴 때만 바꿉니다. 다크 모드에서 어두운 잉크(기본 갈색 등)는
     * 어두운 배경에 묻히므로 같은 색 기운을 살린 밝은 색으로 올려 그립니다.
     */
    fun displayColor(color: Int, darkBackground: Boolean): Int {
        if (!darkBackground) return color
        if (color == HIGHLIGHTER_COLOR) return color
        return if (luminance(color) < 0.34f) lighten(color) else color
    }

    /** 색의 밝기(0=검정, 1=흰색). */
    fun luminance(color: Int): Float {
        val r = (color shr 16 and 0xFF) / 255f
        val g = (color shr 8 and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    /** 같은 색 기운을 남기며 밝게(각 채널을 흰색 쪽으로 당김). */
    private fun lighten(color: Int): Int {
        fun lift(channel: Int): Int = (255f - (255 - channel) * 0.18f).toInt().coerceIn(0, 255)
        val a = color ushr 24 and 0xFF
        val r = lift(color shr 16 and 0xFF)
        val g = lift(color shr 8 and 0xFF)
        val b = lift(color and 0xFF)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * 손글씨 칸 밖으로 나간 좌표를 칸 안으로 당깁니다.
     * 모서리에서 손가락이 칸을 벗어나도 선이 네모 밖으로 삐져나가지 않게 합니다.
     */
    fun clampPoint(x: Float, y: Float, width: Float, height: Float): InkPoint {
        val maxX = if (width > 0f) width else 0f
        val maxY = if (height > 0f) height else 0f
        return InkPoint(x.coerceIn(0f, maxX), y.coerceIn(0f, maxY))
    }

    fun encode(strokes: List<InkStroke>): String {
        val drawable = strokes.filter { it.isDrawable }
        if (drawable.isEmpty()) return ""
        val array = JSONArray()
        for (stroke in drawable) {
            val points = JSONArray()
            for (point in stroke.points) {
                points.put(round(point.x.toDouble()))
                points.put(round(point.y.toDouble()))
            }
            array.put(
                JSONObject().apply {
                    put("c", stroke.color)
                    put("w", round(stroke.width.toDouble()))
                    put("h", if (stroke.highlighter) 1 else 0)
                    put("p", points)
                }
            )
        }
        return JSONObject().apply {
            put("v", VERSION)
            put("s", array)
        }.toString()
    }

    /** 읽을 수 없으면 빈 목록. 예전 버전 메모(손글씨 없음)도 빈 목록입니다. */
    fun decode(text: String): List<InkStroke> {
        if (text.isBlank()) return emptyList()
        return try {
            val root = JSONObject(text)
            val array = root.optJSONArray("s") ?: JSONArray()
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val raw = item.optJSONArray("p") ?: continue
                    val points = buildList {
                        var i = 0
                        while (i + 1 < raw.length()) {
                            add(
                                InkPoint(
                                    x = raw.optDouble(i, 0.0).toFloat(),
                                    y = raw.optDouble(i + 1, 0.0).toFloat(),
                                )
                            )
                            i += 2
                        }
                    }
                    if (points.size < 2) continue
                    add(
                        InkStroke(
                            points = points,
                            color = item.optInt("c", DEFAULT_COLOR),
                            width = item.optDouble("w", DEFAULT_WIDTH_DP.toDouble()).toFloat(),
                            highlighter = item.optInt("h", 0) != 0,
                        )
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** 손글씨가 있는지. */
    fun hasStrokes(text: String): Boolean = decode(text).isNotEmpty()

    /**
     * 올가미([lasso]) 안에 들어간 획의 자리 번호들.
     *
     * 획의 점 중 절반 이상이 올가미 안에 있으면 그 획을 고른 것으로 봅니다.
     * 글자 하나를 그린 획은 점이 여러 개라, 일부만 스쳐도 고르지 않게 하려는 기준입니다.
     */
    fun selected(strokes: List<InkStroke>, lasso: List<InkPoint>): Set<Int> {
        if (lasso.size < 3) return emptySet()
        val result = linkedSetOf<Int>()
        strokes.forEachIndexed { index, stroke ->
            if (stroke.points.isEmpty()) return@forEachIndexed
            val inside = stroke.points.count { containsPoint(lasso, it) }
            if (inside * 2 >= stroke.points.size) result += index
        }
        return result
    }

    /** 지우개가 [x],[y] 근처([radius] dp)를 스친 획의 자리 번호들. */
    fun erased(strokes: List<InkStroke>, x: Float, y: Float, radius: Float): Set<Int> {
        val result = linkedSetOf<Int>()
        strokes.forEachIndexed { index, stroke ->
            val hit = stroke.points.any { point ->
                val dx = point.x - x
                val dy = point.y - y
                dx * dx + dy * dy <= radius * radius
            }
            if (hit) result += index
        }
        return result
    }

    /** 고른 획들의 영역. 없으면 null. */
    fun boundsOf(strokes: List<InkStroke>, indices: Set<Int>): InkBounds? {
        val picked = indices.mapNotNull { strokes.getOrNull(it) }.flatMap { it.points }
        if (picked.isEmpty()) return null
        return InkStroke(picked, DEFAULT_COLOR, DEFAULT_WIDTH_DP).bounds()
    }

    /** 올가미 점 목록이 [point] 를 감싸는지(레이 캐스팅). */
    fun containsPoint(polygon: List<InkPoint>, point: InkPoint): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[j]
            val intersects = (a.y > point.y) != (b.y > point.y) &&
                point.x < (b.x - a.x) * (point.y - a.y) / ((b.y - a.y).takeIf { it != 0f } ?: 1e-6f) + a.x
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    private fun round(value: Double): Double = Math.round(value * 10.0) / 10.0
}
