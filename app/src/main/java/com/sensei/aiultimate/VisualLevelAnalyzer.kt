package com.sensei.aiultimate

import kotlin.math.abs
import kotlin.math.max

data class VisualLevelAssessment(
    val supportTouches: Int,
    val resistanceTouches: Int,
    val nearestSupportDistance: Int?,
    val nearestResistanceDistance: Int?,
    val reaction: String,
    val explanation: String
)

object VisualLevelAnalyzer {
    private data class Point(val y: Int, val candleIndex: Int)

    fun assess(input: List<CandlePixelGeometry>): VisualLevelAssessment {
        val candles = input.sortedBy { it.centerX }.takeLast(40)
        if (candles.size < 8) return VisualLevelAssessment(
            0, 0, null, null, "НЕДОСТАТОЧНО ДАННЫХ",
            "Для поиска повторных уровней нужно минимум 8 распознанных свечей"
        )
        val medianBody = candles.map { it.bodyHeightPixels.coerceAtLeast(1) }.sorted()
            .let { it[it.size / 2] }
        val tolerance = max(3, medianBody)
        val lows = candles.mapIndexed { i, c -> Point(c.lowerWickBottomY ?: c.bodyBottomY, i) }
        val highs = candles.mapIndexed { i, c -> Point(c.upperWickTopY ?: c.bodyTopY, i) }
        val supportZones = clusters(lows, tolerance)
        val resistanceZones = clusters(highs, tolerance)
        val current = candles.last()
        val support = supportZones.filter { it.second >= 2 }.minByOrNull { abs(current.bodyBottomY - it.first) }
        val resistance = resistanceZones.filter { it.second >= 2 }.minByOrNull { abs(current.bodyTopY - it.first) }
        val supportDistance = support?.let { abs(current.bodyBottomY - it.first) }
        val resistanceDistance = resistance?.let { abs(current.bodyTopY - it.first) }
        val lower = current.lowerWickBottomY ?: current.bodyBottomY
        val upper = current.upperWickTopY ?: current.bodyTopY
        val supportReaction = support != null && abs(lower - support.first) <= tolerance * 2 && current.bullishColor == true
        val resistanceReaction = resistance != null && abs(upper - resistance.first) <= tolerance * 2 && current.bearishColor == true
        val reaction = when {
            supportReaction && resistanceReaction -> "ЦЕНА МЕЖДУ ЗОНАМИ — КОНФЛИКТ"
            supportReaction -> "ВОЗМОЖНАЯ РЕАКЦИЯ ОТ ВИЗУАЛЬНОЙ ПОДДЕРЖКИ"
            resistanceReaction -> "ВОЗМОЖНАЯ РЕАКЦИЯ ОТ ВИЗУАЛЬНОГО СОПРОТИВЛЕНИЯ"
            else -> "ПОДТВЕРЖДЁННОЙ РЕАКЦИИ НЕТ"
        }
        val details = "визуальные зоны: поддержка ${support?.second ?: 0} касаний, " +
            "сопротивление ${resistance?.second ?: 0} касаний; дистанция в пикселях S/R " +
            "${supportDistance ?: "—"}/${resistanceDistance ?: "—"}; ${reaction.lowercase()}. " +
            "Это не ценовые уровни: координаты экрана не равны цене."
        return VisualLevelAssessment(support?.second ?: 0, resistance?.second ?: 0,
            supportDistance, resistanceDistance, reaction, details)
    }

    private fun clusters(points: List<Point>, tolerance: Int): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        var group = mutableListOf<Point>()
        for (point in points.sortedBy { it.y }) {
            if (group.isEmpty() || point.y - group.map { it.y }.average() <= tolerance) group.add(point)
            else {
                if (group.map { it.candleIndex }.distinct().size >= 2)
                    result.add(group.map { it.y }.sorted()[group.size / 2] to group.map { it.candleIndex }.distinct().size)
                group = mutableListOf(point)
            }
        }
        if (group.map { it.candleIndex }.distinct().size >= 2)
            result.add(group.map { it.y }.sorted()[group.size / 2] to group.map { it.candleIndex }.distinct().size)
        return result
    }
}
