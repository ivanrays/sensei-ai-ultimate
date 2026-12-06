package com.sensei.aiultimate

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class MarketTrend { UPTREND, DOWNTREND, RANGE, UNCLEAR }

data class MarketStructureSnapshot(
    val trend: MarketTrend,
    val swingHighs: List<Double>,
    val swingLows: List<Double>,
    val support: Double?,
    val resistance: Double?,
    val atr: Double,
    val lastRangeToAtr: Double,
    val bullishRejection: Boolean,
    val bearishRejection: Boolean,
    val notes: List<String>,
    val confluenceScore: Int = 0,
    val preliminaryBias: String = "NO TRADE"
)

data class ExpirySuggestion(
    val seconds: Int?,
    val explanation: String
)

/**
 * Market-structure calculations over OHLC-shaped inputs.
 * This module does not verify data provenance: callers must validate source data.
 * Screen-derived provisional candles must be presented as preliminary diagnostics,
 * never as verified market structure or a trade instruction.
 */
object MarketStructureAnalyzer {
    fun analyze(input: List<Candle>): MarketStructureSnapshot {
        val candles = input.takeLast(120)
        if (candles.size < 12 || candles.any { !it.isValid() }) {
            return MarketStructureSnapshot(
                MarketTrend.UNCLEAR, emptyList(), emptyList(), null, null,
                0.0, 0.0, false, false,
                listOf("Недостаточно корректных OHLC-значений: нужно минимум 12 свечей"),
                0, "NO TRADE"
            )
        }

        val highs = mutableListOf<Double>()
        val lows = mutableListOf<Double>()
        val confirmedHighs = mutableListOf<Pair<Int, Double>>()
        val confirmedLows = mutableListOf<Pair<Int, Double>>()
        for (i in 2 until candles.lastIndex - 1) {
            val c = candles[i]
            if (c.high > candles[i - 1].high && c.high > candles[i - 2].high &&
                c.high >= candles[i + 1].high && c.high >= candles[i + 2].high) {
                highs += c.high
                confirmedHighs += i to c.high
            }
            if (c.low < candles[i - 1].low && c.low < candles[i - 2].low &&
                c.low <= candles[i + 1].low && c.low <= candles[i + 2].low) {
                lows += c.low
                confirmedLows += i to c.low
            }
        }

        val recentHighs = highs.takeLast(3)
        val recentLows = lows.takeLast(3)
        val higherHighs = recentHighs.size >= 2 && recentHighs.zipWithNext().all { it.second > it.first }
        val lowerHighs = recentHighs.size >= 2 && recentHighs.zipWithNext().all { it.second < it.first }
        val higherLows = recentLows.size >= 2 && recentLows.zipWithNext().all { it.second > it.first }
        val lowerLows = recentLows.size >= 2 && recentLows.zipWithNext().all { it.second < it.first }

        val trend = when {
            higherHighs && higherLows -> MarketTrend.UPTREND
            lowerHighs && lowerLows -> MarketTrend.DOWNTREND
            recentHighs.size >= 2 && recentLows.size >= 2 -> MarketTrend.RANGE
            else -> MarketTrend.UNCLEAR
        }

        val trueRanges = candles.zipWithNext().takeLast(14).map { (previous, current) ->
            max(current.high - current.low, max(
                abs(current.high - previous.close),
                abs(current.low - previous.close)
            ))
        }
        val atr = trueRanges.average().takeIf { it.isFinite() } ?: 0.0
        val last = candles.last()
        val lastRange = last.high - last.low
        val rangeRatio = if (atr > 0.0) lastRange / atr else 0.0
        val body = abs(last.close - last.open)
        val lowerWick = min(last.open, last.close) - last.low
        val upperWick = last.high - max(last.open, last.close)
        // A balanced doji with similar upper/lower wicks is not directional rejection.
        // Require one wick to dominate the opposite wick before counting confluence.
        val bullishRejection = lastRange > 0.0 && lowerWick / lastRange >= 0.45 &&
            body / lastRange <= 0.45 && lowerWick >= upperWick * 1.25
        val bearishRejection = lastRange > 0.0 && upperWick / lastRange >= 0.45 &&
            body / lastRange <= 0.45 && upperWick >= lowerWick * 1.25

        val notes = mutableListOf<String>()
        notes += when (trend) {
            MarketTrend.UPTREND -> "Структура HH/HL: повышающиеся максимумы и минимумы"
            MarketTrend.DOWNTREND -> "Структура LH/LL: понижающиеся максимумы и минимумы"
            MarketTrend.RANGE -> "Структура смешанная: вероятный диапазон"
            MarketTrend.UNCLEAR -> "Структура свингов пока не подтверждена"
        }
        if (bullishRejection) notes += "У последней свечи длинная нижняя тень: возможное отвержение более низких цен"
        if (bearishRejection) notes += "У последней свечи длинная верхняя тень: возможное отвержение более высоких цен"

        // A confirmed swing level is used only as a reference. A wick beyond it
        // followed by a close back inside is flagged as a possible failed breakout.
        val resistance = highs.lastOrNull()
        val support = lows.lastOrNull()
        if (resistance != null && last.high > resistance && last.close <= resistance &&
            lastRange > 0.0 && upperWick / lastRange >= 0.30
        ) {
            notes += "Возможный ложный пробой сопротивления: цена вышла выше уровня тенью, но закрылась обратно ниже; требуется подтверждение следующими свечами"
        }
        if (support != null && last.low < support && last.close >= support &&
            lastRange > 0.0 && lowerWick / lastRange >= 0.30
        ) {
            notes += "Возможный ложный пробой поддержки: цена вышла ниже уровня тенью, но закрылась обратно выше; требуется подтверждение следующими свечами"
        }

        // Retest diagnostics use confirmed swing levels that existed before
        // the breakout. A later breakout candle must not redefine its own level.
        val retestTolerance = (atr * 0.15).coerceAtLeast(0.0)
        if (atr > 0.0) {
            val bullishRetest = confirmedHighs.asReversed().any { (swingIndex, level) ->
                val breakoutIndex = (swingIndex + 3 until candles.lastIndex).lastOrNull { index ->
                    candles[index].close > level &&
                        candles[index - 1].close <= level
                }
                breakoutIndex != null && candles.lastIndex > breakoutIndex &&
                    last.low <= level + retestTolerance &&
                    last.low >= level - retestTolerance &&
                    last.close > level && last.close > last.open
            }
            if (bullishRetest) {
                notes += "Возможный успешный ретест сопротивления: пробой закрытием выше ранее подтверждённого уровня, возврат к уровню и закрытие снова выше; нужно наблюдать дальнейшее удержание"
            }

            val bearishRetest = confirmedLows.asReversed().any { (swingIndex, level) ->
                val breakdownIndex = (swingIndex + 3 until candles.lastIndex).lastOrNull { index ->
                    candles[index].close < level &&
                        candles[index - 1].close >= level
                }
                breakdownIndex != null && candles.lastIndex > breakdownIndex &&
                    last.high >= level - retestTolerance &&
                    last.high <= level + retestTolerance &&
                    last.close < level && last.close < last.open
            }
            if (bearishRetest) {
                notes += "Возможный успешный ретест поддержки снизу: пробой закрытием ниже ранее подтверждённого уровня, возврат к уровню и закрытие снова ниже; нужно наблюдать дальнейшее удержание"
            }
        }

        if (rangeRatio > 2.2) notes += "Последний диапазон необычно велик относительно ATR"
        if (rangeRatio < 0.35) notes += "Последний диапазон очень мал относительно ATR"

        // Conservative impulse candidate: expansion, a substantial body and
        // same-direction follow-through. Diagnostic only, never a trade signal.
        val priorRanges = candles.dropLast(1).takeLast(14).map { it.high - it.low }
        val priorAverageRange = priorRanges.average()
        val bodyRatio = if (lastRange > 0.0) body / lastRange else 0.0
        val previous = candles[candles.lastIndex - 1]
        val previousDirection = when {
            previous.close > previous.open -> 1
            previous.close < previous.open -> -1
            else -> 0
        }
        val lastDirection = when {
            last.close > last.open -> 1
            last.close < last.open -> -1
            else -> 0
        }
        if (priorAverageRange > 0.0 && lastRange >= priorAverageRange * 1.25 &&
            bodyRatio >= 0.65 && lastDirection != 0 && lastDirection == previousDirection
        ) {
            notes += if (lastDirection > 0) {
                "Кандидат бычьего импульса: расширение диапазона, крупное тело и продолжение предыдущей свечи; это не сигнал на вход"
            } else {
                "Кандидат медвежьего импульса: расширение диапазона, крупное тело и продолжение предыдущей свечи; это не сигнал на вход"
            }
        }

        // A compact confluence summary is a diagnostic filter, not a trade
        // probability. Conflicting evidence, unclear structure, or abnormal range
        // forces NO TRADE rather than manufacturing a directional bias.
        val bullishImpulse = notes.any { it.contains("Кандидат бычьего импульса") }
        val bearishImpulse = notes.any { it.contains("Кандидат медвежьего импульса") }
        val bullishRetestConfirmed = notes.any { it.contains("успешный ретест сопротивления") }
        val bearishRetestConfirmed = notes.any { it.contains("успешный ретест поддержки") }
        val bullishFailedBreak = notes.any { it.contains("ложный пробой поддержки") }
        val bearishFailedBreak = notes.any { it.contains("ложный пробой сопротивления") }

        var callPoints = 0
        var putPoints = 0
        if (trend == MarketTrend.UPTREND) callPoints += 2
        if (trend == MarketTrend.DOWNTREND) putPoints += 2
        if (bullishImpulse) callPoints++
        if (bearishImpulse) putPoints++
        if (bullishRetestConfirmed) callPoints += 2
        if (bearishRetestConfirmed) putPoints += 2
        if (bullishRejection) callPoints++
        if (bearishRejection) putPoints++
        if (bullishFailedBreak) callPoints++
        if (bearishFailedBreak) putPoints++

        val abnormalRange = rangeRatio > 2.2 || rangeRatio < 0.35
        val conflictingEvidence = callPoints > 0 && putPoints > 0 && abs(callPoints - putPoints) <= 1
        val preliminaryBias = when {
            trend == MarketTrend.UNCLEAR || trend == MarketTrend.RANGE -> "NO TRADE"
            abnormalRange || conflictingEvidence -> "NO TRADE"
            bearishFailedBreak && callPoints > 0 -> "NO TRADE"
            bullishFailedBreak && putPoints > 0 -> "NO TRADE"
            callPoints >= 3 && callPoints - putPoints >= 2 -> "CALL — ТОЛЬКО ПРЕДВАРИТЕЛЬНАЯ ОЦЕНКА"
            putPoints >= 3 && putPoints - callPoints >= 2 -> "PUT — ТОЛЬКО ПРЕДВАРИТЕЛЬНАЯ ОЦЕНКА"
            else -> "NO TRADE"
        }
        val confluenceScore = max(callPoints, putPoints).coerceAtMost(6)
        notes += "Сводная оценка факторов: CALL=$callPoints, PUT=$putPoints из максимум 6; " +
            "это баллы совпадения признаков, не вероятность выигрыша"
        notes += if (preliminaryBias == "NO TRADE") {
            "Фильтр ситуации: NO TRADE — недостаточно согласованных факторов или есть блокирующее условие"
        } else {
            "Фильтр ситуации: $preliminaryBias; это исследовательская диагностика, не команда на сделку"
        }

        return MarketStructureSnapshot(
            trend, highs, lows, lows.lastOrNull(), highs.lastOrNull(),
            atr, rangeRatio, bullishRejection, bearishRejection, notes,
            confluenceScore, preliminaryBias
        )
    }

    /**
     * Conservative duration hint for binary expiry research, not a prediction.
     * Only returns a research horizon when at least 40 valid OHLC candles and a clear trend exist. The caller must verify their source.
     */
    fun suggestExpiry(input: List<Candle>, timeframeSeconds: Int): ExpirySuggestion {
        if (timeframeSeconds !in setOf(60, 180, 300, 900)) {
            return ExpirySuggestion(null, "Таймфрейм не поддерживается или не подтверждён")
        }
        if (input.size < 40 || input.takeLast(120).any { !it.isValid() }) {
            return ExpirySuggestion(null, "Нет 40 корректных OHLC-свечей — экспирация не рассчитывается")
        }
        val structure = analyze(input)
        if (structure.trend == MarketTrend.UNCLEAR || structure.trend == MarketTrend.RANGE) {
            return ExpirySuggestion(null, "Нет направленной структуры — лучше NO TRADE")
        }
        if (structure.lastRangeToAtr > 2.2 || structure.lastRangeToAtr < 0.35) {
            return ExpirySuggestion(null, "Последняя свеча аномальна относительно ATR — экспирация не предлагается")
        }
        val multiplier = when (structure.trend) {
            MarketTrend.UPTREND, MarketTrend.DOWNTREND -> 2
            else -> return ExpirySuggestion(null, "Структура не подтверждена")
        }
        return ExpirySuggestion(
            timeframeSeconds * multiplier,
            "Ориентир 2 свечи выбранного таймфрейма; это не гарантия и не команда на вход"
        )
    }
}
