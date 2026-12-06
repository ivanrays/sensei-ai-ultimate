package com.sensei.aiultimate

/**
 * Conservative interpretation of candle colors, sequence and wick geometry.
 * Coordinates are screen pixels, not verified market OHLC.
 */
data class CandleVisualContextAssessment(
    val ready: Boolean,
    val direction: String,
    val candleBalance: String,
    val wickBehavior: String,
    val explanation: String
)

object CandleVisualContextAnalyzer {
    fun assess(input: List<CandlePixelGeometry>): CandleVisualContextAssessment {
        val candles = input.sortedBy { it.centerX }.takeLast(40)
        if (candles.size < 12) return CandleVisualContextAssessment(
            false, "НЕ ОПРЕДЕЛЕНО", "недостаточно свечей", "недостаточно данных",
            "Нужно минимум 12 свечей; экранная геометрия не является подтверждёнными рыночными OHLC"
        )
        val known = candles.count { it.bullishColor != null && it.bearishColor != null }
        val unknown = candles.size - known
        val ratio = known.toDouble() / candles.size
        if (ratio < 0.75) return CandleVisualContextAssessment(
            false, "НЕ ОПРЕДЕЛЕНО", "есть неоднозначных свечей: $unknown",
            "не оценивается",
            "Недостаточно однозначно распознанных цветов; это не подтверждённые рыночные OHLC"
        )

        val classified = candles.filter { it.bullishColor != null && it.bearishColor != null }
        val bullish = classified.count { it.bullishColor == true }
        val bearish = classified.count { it.bearishColor == true }
        val bullishRatio = bullish.toDouble() / classified.size
        val direction = when {
            bullishRatio >= 0.65 -> "ПРЕДВАРИТЕЛЬНО ВВЕРХ"
            bullishRatio <= 0.35 -> "ПРЕДВАРИТЕЛЬНО ВНИЗ"
            else -> "СМЕШАННОЕ ДВИЖЕНИЕ"
        }
        val balance = "зелёных $bullish, красных $bearish, неоднозначных $unknown"
        val recent = candles
        val upperWicks = recent.count { c ->
            val wick = c.upperWickTopY?.let { (c.bodyTopY - it).coerceAtLeast(0) } ?: 0
            wick >= c.bodyHeightPixels.coerceAtLeast(1) * 1.2
        }
        val lowerWicks = recent.count { c ->
            val wick = c.lowerWickBottomY?.let { (it - c.bodyBottomY).coerceAtLeast(0) } ?: 0
            wick >= c.bodyHeightPixels.coerceAtLeast(1) * 1.2
        }
        val wickText = when {
            upperWicks >= 3 -> "повторяются длинные тени сверху — возможное отвержение верхних цен; кластер верхних теней обнаружен"
            lowerWicks >= 3 -> "повторяются длинные тени снизу — возможное отвержение нижних цен; кластер нижних теней обнаружен"
            else -> "устойчивого повторения длинных теней не обнаружено"
        }
        return CandleVisualContextAssessment(
            true, direction, balance, wickText,
            "Цветовой баланс: $balance; направление: $direction; $wickText. " +
                "Это предварительная интерпретация пикселей, не подтверждённые рыночные OHLC."
        )
    }
}
