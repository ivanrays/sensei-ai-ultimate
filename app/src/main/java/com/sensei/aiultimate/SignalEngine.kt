package com.sensei.aiultimate

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class Candle(
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val timestamp: Long = 0L
) {
    fun isValid(): Boolean =
        open.isFinite() && high.isFinite() && low.isFinite() && close.isFinite() &&
            high >= max(open, close) && low <= min(open, close) && high >= low
}

enum class TradeDecision { CALL, PUT, NO_TRADE }

data class SignalAssessment(
    val decision: TradeDecision,
    val score: Int,
    val reasons: List<String>,
    val warnings: List<String>
)

/**
 * Rule-based baseline for OHLC data after it has been reliably extracted.
 * It deliberately abstains on short, malformed or conflicting datasets.
 * This is not a profitability claim and is not connected to screenshot pixels yet.
 */
object SignalEngine {
    fun assess(input: List<Candle>): SignalAssessment {
        val candles = input.takeLast(120)
        if (candles.size < 40 || candles.any { !it.isValid() }) {
            return SignalAssessment(
                TradeDecision.NO_TRADE, 0,
                listOf("Недостаточно достоверных свечных данных: нужно минимум 40 корректных свечей"),
                listOf("Сигнал заблокирован до проверки качества OHLC")
            )
        }

        val closes = candles.map { it.close }
        val fastEma = ema(closes.takeLast(20), 9)
        val slowEma = ema(closes, 21)
        val previousSlow = ema(closes.dropLast(1), 21)
        val last = candles.last()
        val previous = candles[candles.lastIndex - 1]
        val averageRange = candles.takeLast(14).map { it.high - it.low }.average()
        val lastRange = max(0.0, last.high - last.low)
        val body = abs(last.close - last.open)
        val bodyRatio = if (lastRange > 0.0) body / lastRange else 0.0

        val recent = candles.takeLast(20)
        val priorHigh = recent.dropLast(1).maxOf { it.high }
        val priorLow = recent.dropLast(1).minOf { it.low }
        val bullishBreak = last.close > priorHigh
        val bearishBreak = last.close < priorLow
        val bullishMomentum = last.close > last.open && last.close > previous.close
        val bearishMomentum = last.close < last.open && last.close < previous.close
        val upTrend = fastEma > slowEma && slowEma > previousSlow
        val downTrend = fastEma < slowEma && slowEma < previousSlow
        val volatilityOkay = averageRange > 0.0 && lastRange in (averageRange * 0.35)..(averageRange * 2.2)

        var call = 0
        var put = 0
        val callReasons = mutableListOf<String>()
        val putReasons = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (upTrend) { call += 2; callReasons += "EMA 9 выше EMA 21, наклон тренда положительный" }
        if (downTrend) { put += 2; putReasons += "EMA 9 ниже EMA 21, наклон тренда отрицательный" }
        if (bullishBreak) { call += 2; callReasons += "Закрытие выше локального максимума" }
        if (bearishBreak) { put += 2; putReasons += "Закрытие ниже локального минимума" }
        if (bullishMomentum) { call += 1; callReasons += "Подтверждён бычий импульс двумя закрытиями" }
        if (bearishMomentum) { put += 1; putReasons += "Подтверждён медвежий импульс двумя закрытиями" }
        if (bodyRatio >= 0.55) {
            if (last.close > last.open) call++ else if (last.close < last.open) put++
        } else {
            warnings += "Тело последней свечи небольшое относительно диапазона"
        }
        if (!volatilityOkay) warnings += "Диапазон последней свечи аномально мал или велик"
        if (call > 0 && put > 0 && abs(call - put) <= 1) {
            warnings += "Факторы направления противоречат друг другу"
        }

        val decision = when {
            volatilityOkay && call >= 4 && call - put >= 2 -> TradeDecision.CALL
            volatilityOkay && put >= 4 && put - call >= 2 -> TradeDecision.PUT
            else -> TradeDecision.NO_TRADE
        }
        val rawScore = max(call, put) * 12 + abs(call - put) * 5
        val score = min(85, rawScore)
        val reasons = when (decision) {
            TradeDecision.CALL -> callReasons
            TradeDecision.PUT -> putReasons
            TradeDecision.NO_TRADE -> listOf("Нет достаточного согласия независимых факторов", "Ожидание более чистой структуры")
        }
        return SignalAssessment(decision, if (decision == TradeDecision.NO_TRADE) min(score, 35) else score, reasons, warnings)
    }

    private fun ema(values: List<Double>, period: Int): Double {
        if (values.isEmpty()) return 0.0
        val alpha = 2.0 / (period + 1.0)
        var value = values.first()
        for (i in 1 until values.size) value = values[i] * alpha + value * (1.0 - alpha)
        return value
    }
}
