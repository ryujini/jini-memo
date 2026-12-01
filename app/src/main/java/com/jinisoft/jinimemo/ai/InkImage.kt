package com.jinisoft.jinimemo.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Base64
import com.jinisoft.jinimemo.data.InkStroke
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * 손글씨 획을 그림(PNG)으로 그려 Gemini 같은 이미지 API 에 보냅니다.
 * 화면 배율과 상관없이 흰 바탕에 진한 글씨로 그려 인식률을 높입니다.
 */
object InkImage {

    fun render(strokes: List<InkStroke>, targetWidth: Int = 1080): Bitmap? {
        val drawable = strokes.filter { it.points.size >= 2 }
        if (drawable.isEmpty()) return null
        val bounds = drawable.map { it.bounds() }.reduce { a, b ->
            com.jinisoft.jinimemo.data.InkBounds(
                left = minOf(a.left, b.left),
                top = minOf(a.top, b.top),
                right = maxOf(a.right, b.right),
                bottom = maxOf(a.bottom, b.bottom),
            )
        }
        val padding = 48f
        val width = (bounds.right - bounds.left).coerceAtLeast(1f)
        val height = (bounds.bottom - bounds.top).coerceAtLeast(1f)
        val scale = (targetWidth - padding * 2) / width
        val outHeight = ((height * scale) + padding * 2).toInt().coerceIn(64, max(64, targetWidth * 2))

        val bitmap = Bitmap.createBitmap(targetWidth, outHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.BLACK
        }
        val path = Path()
        for (stroke in drawable) {
            path.reset()
            var previous = 0f to 0f
            stroke.points.forEachIndexed { index, point ->
                val x = (point.x - bounds.left) * scale + padding
                val y = (point.y - bounds.top) * scale + padding
                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    val midX = (previous.first + x) / 2f
                    val midY = (previous.second + y) / 2f
                    path.quadTo(previous.first, previous.second, midX, midY)
                }
                previous = x to y
            }
            if (stroke.points.size >= 2) {
                path.lineTo(previous.first, previous.second)
            }
            paint.color = if (stroke.highlighter) Color.rgb(120, 120, 120) else Color.BLACK
            paint.strokeWidth = max(5f, stroke.width * scale * 0.75f)
            canvas.drawPath(path, paint)
        }
        return bitmap
    }

    fun toPng(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    fun toBase64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun fromBase64(text: String): Bitmap? = try {
        val bytes = Base64.decode(text, Base64.DEFAULT)
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (e: Exception) {
        null
    }
}
