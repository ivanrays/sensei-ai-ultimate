package com.sensei.aiultimate

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

data class FrameDiagnostics(
    val width: Int,
    val height: Int,
    val sampledPixels: Int,
    val contrast: Double,
    val redLikeRatio: Double,
    val greenLikeRatio: Double,
    val chartLike: Boolean,
    val message: String
)

/**
 * Conservative image-only diagnostics.
 *
 * This does NOT infer market direction. It measures basic visual properties so
 * later candle/footprint recognition can reject unreadable or unsuitable frames.
 */
object FrameAnalyzer {
    fun inspect(bitmap: Bitmap): FrameDiagnostics {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 2 || height < 2) {
            return FrameDiagnostics(width, height, 0, 0.0, 0.0, 0.0, false, "Кадр слишком маленький")
        }

        val stepX = max(1, width / 180)
        val stepY = max(1, height / 180)
        var count = 0
        var sum = 0.0
        var sumSquares = 0.0
        var red = 0
        var green = 0

        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val color = bitmap.getPixel(x, y)
                val r = (color shr 16) and 0xff
                val g = (color shr 8) and 0xff
                val b = color and 0xff
                val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
                sum += luminance
                sumSquares += luminance * luminance
                if (r > g * 1.22 && r > b * 1.18 && r > 90) red++
                if (g > r * 1.18 && g > b * 1.10 && g > 80) green++
                count++
                x += stepX
            }
            y += stepY
        }

        val mean = if (count > 0) sum / count else 0.0
        val variance = if (count > 0) max(0.0, sumSquares / count - mean * mean) else 0.0
        val contrast = kotlin.math.sqrt(variance)
        val redRatio = if (count > 0) red.toDouble() / count else 0.0
        val greenRatio = if (count > 0) green.toDouble() / count else 0.0
        val chartLike = count >= 100 && contrast >= 12.0 && (redRatio + greenRatio) >= 0.001

        val message = when {
            count < 100 -> "Недостаточно пикселей для проверки"
            contrast < 12.0 -> "Кадр малоконтрастный: проверь масштаб и видимость графика"
            !chartLike -> "График не подтверждён: покажи свечи крупнее и убери лишние панели"
            else -> "Кадр получен. Цветовые признаки найдены; направление рынка пока не определяется"
        }

        return FrameDiagnostics(
            width, height, count, contrast,
            min(1.0, redRatio), min(1.0, greenRatio),
            chartLike, message
        )
    }
}
