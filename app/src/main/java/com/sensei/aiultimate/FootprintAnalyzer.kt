package com.sensei.aiultimate

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

enum class FootprintBias { BUYERS, SELLERS, BALANCED, UNKNOWN }

data class FootprintDiagnostics(
    val detected: Boolean,
    val bias: FootprintBias,
    val buyPressure: Double,
    val sellPressure: Double,
    val activeRows: Int,
    val imbalanceRows: Int,
    val confidence: Int,
    val note: String
)

/**
 * Visual footprint-panel pre-detector.
 *
 * It measures red/green activity by horizontal price rows. It does NOT claim
 * to read Bid x Ask numbers, volume, delta or CVD from pixels. Those values
 * require OCR plus reliable cell/column recognition and source validation.
 */
object FootprintAnalyzer {
    fun inspect(bitmap: Bitmap): FootprintDiagnostics {
        if (bitmap.width < 120 || bitmap.height < 120) return unknown("Изображение слишком маленькое")

        val left = bitmap.width / 12
        val right = bitmap.width - bitmap.width / 12
        val top = bitmap.height / 3
        val bottom = bitmap.height - bitmap.height / 12
        val rows = 36
        val rowRed = IntArray(rows)
        val rowGreen = IntArray(rows)
        var redTotal = 0
        var greenTotal = 0
        var coloredTotal = 0

        val stepX = max(1, (right - left) / 260)
        val stepY = max(1, (bottom - top) / rows)
        var y = top
        while (y < bottom) {
            val row = min(rows - 1, (y - top) / stepY)
            var x = left
            while (x < right) {
                val c = bitmap.getPixel(x, y)
                val r = (c shr 16) and 255
                val g = (c shr 8) and 255
                val b = c and 255
                val isRed = r > 105 && r > g * 1.28 && r > b * 1.15
                val isGreen = g > 95 && g > r * 1.20 && g > b * 1.08
                if (isRed) { rowRed[row]++; redTotal++; coloredTotal++ }
                else if (isGreen) { rowGreen[row]++; greenTotal++; coloredTotal++ }
                x += stepX
            }
            y += stepY
        }

        val active = (0 until rows).count { rowRed[it] + rowGreen[it] >= 2 }
        val imbalance = (0 until rows).count {
            val total = rowRed[it] + rowGreen[it]
            total >= 3 && max(rowRed[it], rowGreen[it]).toDouble() / total >= 0.70
        }
        val total = redTotal + greenTotal
        val buy = if (total > 0) greenTotal.toDouble() / total else 0.0
        val sell = if (total > 0) redTotal.toDouble() / total else 0.0

        // Require a distributed, row-structured red/green panel; candles alone
        // are not enough evidence to call this a footprint.
        val detected = coloredTotal >= 90 && active >= 9 && imbalance >= 3
        val bias = when {
            !detected -> FootprintBias.UNKNOWN
            buy >= 0.62 -> FootprintBias.BUYERS
            sell >= 0.62 -> FootprintBias.SELLERS
            else -> FootprintBias.BALANCED
        }
        val confidence = if (detected) min(55, 20 + active + imbalance) else 0
        val note = when {
            detected -> "Обнаружена структура, похожая на Footprint. Это визуальная оценка цвета, не Bid×Ask/Delta"
            else -> "Footprint не подтверждён: нужен крупный вид таблицы Bid×Ask"
        }
        return FootprintDiagnostics(detected, bias, buy, sell, active, imbalance, confidence, note)
    }

    private fun unknown(note: String) = FootprintDiagnostics(
        false, FootprintBias.UNKNOWN, 0.0, 0.0, 0, 0, 0, note
    )
}
