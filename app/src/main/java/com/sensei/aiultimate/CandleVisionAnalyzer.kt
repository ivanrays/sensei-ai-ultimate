package com.sensei.aiultimate

import android.graphics.Bitmap
import kotlin.math.max

data class CandleVisionResult(
    val detected: Int,
    val bullish: Int,
    val bearish: Int,
    val confidence: Int,
    val message: String
)

/**
 * First-pass visual candle locator.
 * It only detects colored candle-like vertical bodies in the central chart area.
 * It does not infer OHLC, trend, or a trading direction.
 */
object CandleVisionAnalyzer {
    fun inspect(bitmap: Bitmap): CandleVisionResult {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 80 || height < 120) {
            return CandleVisionResult(0, 0, 0, 0, "область графика слишком мала")
        }

        val left = (width * 0.04f).toInt()
        val right = (width * 0.96f).toInt()
        val top = (height * 0.12f).toInt()
        val bottom = (height * 0.80f).toInt()
        val step = max(1, minOf(width, height) / 420)
        val active = mutableListOf<Column>()
        var x = left
        while (x < right) {
            var red = 0
            var green = 0
            var minY = bottom
            var maxY = top
            var y = top
            while (y < bottom) {
                val color = bitmap.getPixel(x, y)
                val r = (color shr 16) and 0xff
                val g = (color shr 8) and 0xff
                val b = color and 0xff
                val isRed = r >= 125 && r > g * 1.28 && r > b * 1.18
                val isGreen = g >= 115 && g > r * 1.18 && g > b * 1.08
                if (isRed || isGreen) {
                    if (isRed) red++ else green++
                    minY = minOf(minY, y)
                    maxY = maxOf(maxY, y)
                }
                y += step
            }
            if (red + green >= 3 && maxY - minY >= step * 2) {
                active.add(Column(x, red, green, minY, maxY))
            }
            x += step
        }

        if (active.isEmpty()) {
            return CandleVisionResult(0, 0, 0, 0, "цветные тела свечей не подтверждены")
        }

        val groups = mutableListOf<MutableList<Column>>()
        active.forEach { col ->
            val last = groups.lastOrNull()
            if (last == null || col.x - last.last().x > step * 3) {
                groups.add(mutableListOf(col))
            } else {
                last.add(col)
            }
        }

        val candidates = groups.filter { group ->
            val span = group.last().x - group.first().x + step
            val colored = group.sumOf { it.red + it.green }
            span >= step * 2 && span <= max(step * 14, width / 28) && colored >= 6
        }
        var bullish = 0
        var bearish = 0
        candidates.forEach { group ->
            val red = group.sumOf { it.red }
            val green = group.sumOf { it.green }
            if (green > red * 1.15) bullish++
            else if (red > green * 1.15) bearish++
        }
        val classified = bullish + bearish
        val confidence = if (candidates.isEmpty()) 0
            else ((classified.toFloat() / candidates.size) * 100).toInt()
        val message = when {
            candidates.size < 5 -> "найдено мало кандидатов свечей (" + candidates.size + "); OHLC не извлечён"
            confidence < 60 -> "цвет свечей неоднозначен; OHLC не извлечён"
            else -> "кандидаты свечей: " + candidates.size + " (зелёных " + bullish + ", красных " + bearish + "); требуется проверка геометрии OHLC"
        }
        return CandleVisionResult(candidates.size, bullish, bearish, confidence, message)
    }

    private data class Column(
        val x: Int,
        val red: Int,
        val green: Int,
        val minY: Int,
        val maxY: Int
    )
}
