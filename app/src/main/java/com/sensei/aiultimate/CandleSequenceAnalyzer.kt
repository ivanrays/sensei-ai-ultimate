package com.sensei.aiultimate

import kotlin.math.abs

data class CandleSequenceAssessment(
    val accepted: Boolean,
    val candleCount: Int,
    val spacingConsistency: Int,
    val marketTrend: MarketTrend,
    val swingHighCount: Int,
    val swingLowCount: Int,
    val notes: List<String>
)

/**
 * Validates a pixel-derived candle-candidate sequence before preliminary market-structure
 * diagnostics. These values are not exchange-verified OHLC. It never produces CALL/PUT
 * and never connects to notification delivery.
 */
object CandleSequenceAnalyzer {
    fun assess(candidates: List<CandlePriceCandidate>): CandleSequenceAssessment {
        val ordered = candidates.sortedBy { it.centerX }
        if (ordered.size < 12) {
            return rejected(ordered.size, "Для предварительной экранной структуры HH/HL или LH/LL нужно минимум 12 кандидатов")
        }
        val gaps = ordered.zipWithNext { a, b -> b.centerX - a.centerX }
        if (gaps.any { it <= 0 }) {
            return rejected(ordered.size, "Позиции свечей повторяются или идут в неверном порядке")
        }
        val medianGap = gaps.sorted()[gaps.size / 2].toDouble()
        if (medianGap <= 0.0) return rejected(ordered.size, "Не удалось оценить расстояние между свечами")
        val meanDeviation = gaps.map { abs(it - medianGap) }.average()
        val consistency = (100.0 * (1.0 - meanDeviation / medianGap))
            .toInt().coerceIn(0, 100)
        if (consistency < 55) {
            return CandleSequenceAssessment(
                false, ordered.size, consistency, MarketTrend.UNCLEAR, 0, 0,
                listOf("Слишком неравномерный шаг свечей ($consistency% < 55%): возможны лишние цветные элементы, пропуски или неверное выделение графика")
            )
        }

        val reconstruction = OhlcCandidateReconstructor.reconstruct(ordered)
        if (!reconstruction.readyForAnalysis) {
            return CandleSequenceAssessment(
                false, ordered.size, consistency, MarketTrend.UNCLEAR, 0, 0,
                listOf("Последовательность найдена, но OHLC-кандидаты не прошли строгую проверку",
                    reconstruction.explanation)
            )
        }

        val structure = MarketStructureAnalyzer.analyze(reconstruction.candles)
        if (structure.trend == MarketTrend.UNCLEAR) {
            return CandleSequenceAssessment(
                false, ordered.size, consistency, structure.trend,
                structure.swingHighs.size, structure.swingLows.size,
                structure.notes + "Недостаточно подтверждённых свингов для предварительной экранной диагностики"
            )
        }
        return CandleSequenceAssessment(
            true, ordered.size, consistency, structure.trend,
            structure.swingHighs.size, structure.swingLows.size,
            structure.notes
        )
    }

    private fun rejected(count: Int, reason: String) = CandleSequenceAssessment(
        false, count, 0, MarketTrend.UNCLEAR, 0, 0, listOf(reason)
    )
}
