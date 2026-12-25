package ru.emotioncontrol.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import ru.emotioncontrol.emotions.domain.DayStats

/** Мини-график виджета. Правила те же, что у графика месяца: столбики одной высоты, сегменты по долям групп. */
fun miniChart(days: List<DayStats>, widthPx: Int, heightPx: Int, density: Float, emptyColor: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val gap = 2 * density
    val radius = 3 * density
    val slot = widthPx.toFloat() / days.size
    val bar = slot - 4 * density
    days.forEachIndexed { index, day ->
        val left = slot * index + (slot - bar) / 2
        if (day.segments.isEmpty()) {
            paint.color = emptyColor
            canvas.drawRoundRect(RectF(left, heightPx - 4 * density, left + bar, heightPx.toFloat()), radius, radius, paint)
        } else {
            val available = heightPx - gap * (day.segments.size - 1)
            var bottom = heightPx.toFloat()
            day.segments.forEach { segment ->
                val part = available * segment.share
                paint.color = segment.group.background
                canvas.drawRoundRect(RectF(left, bottom - part, left + bar, bottom), radius, radius, paint)
                bottom -= part + gap
            }
        }
    }
    return bitmap
}
