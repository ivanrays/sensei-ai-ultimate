package com.sensei.aiultimate

import kotlin.math.max
import kotlin.math.min

data class CandlePatternAssessment(
    val pattern: String,
    val momentum: String,
    val explanation: String
)

/**
 * Offline candle-pattern diagnostics derived from screenshot geometry.
 * Pixel geometry is not verified OHLC, so this analyzer never emits trade signals.
 */
object CandlePatternAnalyzer {
    fun assess(input: List<CandlePixelGeometry>): CandlePatternAssessment {
        val candles = input.sortedBy { it.centerX }.takeLast(20)
        if (candles.size < 3) {
            return CandlePatternAssessment(
                "НЕДОСТАТОЧНО ДАННЫХ",
                "не оценивается",
                "Для свечных моделей нужно минимум 3 распознанные свечи"
            )
        }

        val previous = candles[candles.lastIndex - 1]
        val last = candles.last()
        val previousBull = previous.bullishColor == true
        val previousBear = previous.bearishColor == true
        val lastBull = last.bullishColor == true
        val lastBear = last.bearishColor == true

        val bullishEngulfing = previousBear && lastBull &&
            last.bodyTopY <= previous.bodyTopY &&
            last.bodyBottomY >= previous.bodyBottomY
        val bearishEngulfing = previousBull && lastBear &&
            last.bodyTopY <= previous.bodyTopY &&
            last.bodyBottomY >= previous.bodyBottomY

        val upperWick = last.upperWickTopY?.let { (last.bodyTopY - it).coerceAtLeast(0) } ?: 0
        val lowerWick = last.lowerWickBottomY?.let { (it - last.bodyBottomY).coerceAtLeast(0) } ?: 0
        val body = last.bodyHeightPixels.coerceAtLeast(1)
        val totalRange = body + upperWick + lowerWick
        val doji = body.toDouble() / totalRange <= 0.18
        val upperPin = upperWick >= body * 1.8 && lowerWick <= body * 0.8
        val lowerPin = lowerWick >= body * 1.8 && upperWick <= body * 0.8

        val pattern = when {
            bullishEngulfing -> "ВОЗМОЖНОЕ БЫЧЬЕ ПОГЛОЩЕНИЕ"
            bearishEngulfing -> "ВОЗМОЖНОЕ МЕДВЕЖЬЕ ПОГЛОЩЕНИЕ"
            doji -> "ВОЗМОЖНЫЙ DOJI — НЕОПРЕДЕЛЁННОСТЬ"
            upperPin -> "ДЛИННАЯ ВЕРХНЯЯ ТЕНЬ — ОТКАЗ ОТ ВЫСОКИХ ЦЕН"
            lowerPin -> "ДЛИННАЯ НИЖНЯЯ ТЕНЬ — ОТКАЗ ОТ НИЗКИХ ЦЕН"
            else -> "ЯВНАЯ МОДЕЛЬ НЕ ОБНАРУЖЕНА"
        }

        val recent = candles.takeLast(5)
        val averageBody = recent.dropLast(1).map { it.bodyHeightPixels }.average().coerceAtLeast(1.0)
        val momentum = when {
            last.bodyHeightPixels >= averageBody * 1.5 -> "последнее тело заметно больше предыдущих: возможное ускорение"
            last.bodyHeightPixels <= averageBody * 0.55 -> "последнее тело сжалось: возможное ослабление"
            else -> "размер последнего тела близок к недавнему среднему"
        }

        val caveat = "Модель определяется по пиксельной геометрии, а не по биржевым OHLC; требуется проверка на реальном графике."
        return CandlePatternAssessment(pattern, momentum, "$pattern; $momentum. $caveat")
    }
}
