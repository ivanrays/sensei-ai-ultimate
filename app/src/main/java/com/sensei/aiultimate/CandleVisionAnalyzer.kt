package com.sensei.aiultimate

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

data class CandleVisionResult(
    val detected: Int,
    val bullish: Int,
    val bearish: Int,
    val confidence: Int,
    val message: String,
    val chartTop: Int = 0,
    val chartBottom: Int = 0,
    val medianBodyHeight: Int = 0,
    val spacingConsistency: Int = 0
)

/**
 * Conservative first-stage candle-body detector.
 *
 * It searches the central screen area for separated red/green vertical bodies and
 * reports only image geometry. It deliberately does not convert screen pixels to
 * OHLC prices: that requires chart-axis calibration and reliable chart-region detection.
 */
object CandleVisionAnalyzer {
    fun inspect(bitmap: Bitmap): CandleVisionResult {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 160 || height < 240) {
            return CandleVisionResult(0, 0, 0, 0, "экран слишком мал для поиска свечей")
        }

        // Exclude the very top status/header and bottom navigation area. This is a
        // broad search window, not a claim that every chart app places its chart here.
        val left = (width * 0.035f).toInt()
        val right = (width * 0.965f).toInt()
        val top = (height * 0.10f).toInt()
        val bottom = (height * 0.82f).toInt()
        val step = max(1, min(width, height) / 480)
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
                val a = (color ushr 24) and 0xff
                val r = (color ushr 16) and 0xff
                val g = (color ushr 8) and 0xff
                val b = color and 0xff
                if (a > 180) {
                    val isRed = r >= 125 && r > g * 1.28 && r > b * 1.18
                    val isGreen = g >= 115 && g > r * 1.18 && g > b * 1.08
                    if (isRed || isGreen) {
                        if (isRed) red++ else green++
                        minY = min(minY, y)
                        maxY = max(maxY, y)
                    }
                }
                y += step
            }
            if (red + green >= 3 && maxY - minY >= step * 2) {
                active.add(Column(x, red, green, minY, maxY))
            }
            x += step
        }

        if (active.isEmpty()) {
            return CandleVisionResult(0, 0, 0, 0, "цветные свечные тела не найдены в области поиска",
                top, bottom)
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

        val candidates = groups.mapNotNull { group ->
            val span = group.last().x - group.first().x + step
            val red = group.sumOf { it.red }
            val green = group.sumOf { it.green }
            val pixels = red + green
            val bodyTop = group.minOf { it.minY }
            val bodyBottom = group.maxOf { it.maxY }
            val bodyHeight = bodyBottom - bodyTop + 1
            val maxAllowedWidth = max(step * 14, width / 28)
            // Reject broad colored panels and tiny isolated anti-aliasing fragments.
            if (span < step * 2 || span > maxAllowedWidth ||
                pixels < 6 || bodyHeight < step * 3) {
                null
            } else {
                BodyCandidate(
                    centerX = (group.first().x + group.last().x) / 2,
                    top = bodyTop,
                    bottom = bodyBottom,
                    height = bodyHeight,
                    redPixels = red,
                    greenPixels = green
                )
            }
        }

        if (candidates.isEmpty()) {
            return CandleVisionResult(0, 0, 0, 0,
                "цветные элементы найдены, но не прошли геометрическую проверку свечного тела",
                top, bottom)
        }

        var bullish = 0
        var bearish = 0
        candidates.forEach { candidate ->
            when {
                candidate.greenPixels > candidate.redPixels * 1.15 -> bullish++
                candidate.redPixels > candidate.greenPixels * 1.15 -> bearish++
            }
        }
        val classified = bullish + bearish
        val confidence = ((classified.toFloat() / candidates.size) * 100).toInt()
        val heights = candidates.map { it.height }.sorted()
        val medianHeight = heights[heights.size / 2]
        val gaps = candidates.zipWithNext { a, b -> b.centerX - a.centerX }.filter { it > 0 }
        val spacingConsistency = if (gaps.size < 2) 0 else {
            val mean = gaps.average()
            val deviation = gaps.map { kotlin.math.abs(it - mean) }.average()
            (100.0 * (1.0 - deviation / mean.coerceAtLeast(1.0))).toInt().coerceIn(0, 100)
        }

        val message = when {
            candidates.size < 5 ->
                "найдено только ${candidates.size} кандидатов тел свечей; OHLC не извлечён"
            confidence < 60 ->
                "цвет тел неоднозначен (${confidence}% классификации); OHLC не извлечён"
            else ->
                "кандидаты тел: ${candidates.size} (зелёных ${bullish}, красных ${bearish}); " +
                    "геометрия: медиана высоты ${medianHeight}px, равномерность шага ${spacingConsistency}%; " +
                    "тени и цены OHLC ещё не восстановлены"
        }

        return CandleVisionResult(
            detected = candidates.size,
            bullish = bullish,
            bearish = bearish,
            confidence = confidence,
            message = message,
            chartTop = top,
            chartBottom = bottom,
            medianBodyHeight = medianHeight,
            spacingConsistency = spacingConsistency
        )
    }

    private data class Column(
        val x: Int,
        val red: Int,
        val green: Int,
        val minY: Int,
        val maxY: Int
    )

    private data class BodyCandidate(
        val centerX: Int,
        val top: Int,
        val bottom: Int,
        val height: Int,
        val redPixels: Int,
        val greenPixels: Int
    )
}
