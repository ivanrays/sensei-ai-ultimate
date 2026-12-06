package com.sensei.aiultimate

data class OhlcReconstructionResult(
    val candles: List<Candle>,
    val accepted: Int,
    val rejected: Int,
    val readyForAnalysis: Boolean,
    val explanation: String
)

/**
 * Conservative conversion of screen-derived candidates into provisional OHLC.
 * It requires both wick endpoints and an unambiguous candle color.
 * Output remains provisional and must not drive live trade alerts.
 */
object OhlcCandidateReconstructor {
    fun reconstruct(candidates: List<CandlePriceCandidate>): OhlcReconstructionResult {
        if (candidates.size < 5) {
            return OhlcReconstructionResult(
                emptyList(), 0, candidates.size, false,
                "Нужно минимум 5 кандидатов свечей для предварительной реконструкции"
            )
        }

        val ordered = candidates.sortedBy { it.centerX }
        if (ordered.zipWithNext().any { (a, b) -> b.centerX <= a.centerX }) {
            return OhlcReconstructionResult(
                emptyList(), 0, candidates.size, false,
                "Координаты свечей повторяются или не упорядочиваются"
            )
        }

        val candles = ordered.mapNotNull { candidate ->
            val isBullish = candidate.bullishColor == true && candidate.bearishColor != true
            val isBearish = candidate.bearishColor == true && candidate.bullishColor != true
            if (!isBullish && !isBearish) return@mapNotNull null
            if (!candidate.upperWickDetected || !candidate.lowerWickDetected) return@mapNotNull null

            val bodyHigh = maxOf(candidate.bodyTopPrice, candidate.bodyBottomPrice)
            val bodyLow = minOf(candidate.bodyTopPrice, candidate.bodyBottomPrice)
            val high = candidate.estimatedHigh
            val low = candidate.estimatedLow
            if (!listOf(bodyHigh, bodyLow, high, low).all { it.isFinite() } ||
                high < bodyHigh || low > bodyLow || high <= low
            ) return@mapNotNull null

            val open = if (isBullish) bodyLow else bodyHigh
            val close = if (isBullish) bodyHigh else bodyLow
            Candle(open = open, high = high, low = low, close = close)
                .takeIf { it.isValid() }
        }

        val rejected = candidates.size - candles.size
        val minimumAccepted = maxOf(5, kotlin.math.ceil(candidates.size * 0.8).toInt())
        val ready = candles.size >= minimumAccepted
        return OhlcReconstructionResult(
            candles = if (ready) candles else emptyList(),
            accepted = candles.size,
            rejected = rejected,
            readyForAnalysis = ready,
            explanation = if (ready) {
                "Предварительные OHLC-кандидаты прошли геометрические проверки; " +
                    "это не подтверждённые рыночные данные и не торговый сигнал"
            } else {
                "Отклонено слишком много свечей: принято ${candles.size} из ${candidates.size}; " +
                    "OHLC не передаются анализатору"
            }
        )
    }
}
