package com.sensei.aiultimate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleVisualContextAnalyzerTest {
    private fun candle(
        index: Int,
        top: Int,
        bullish: Boolean? = true,
        bodyHeight: Int = 5,
        upperWick: Int? = null,
        lowerWick: Int? = null
    ) = CandlePixelGeometry(
        centerX = index * 12,
        bodyTopY = top,
        bodyBottomY = top + bodyHeight,
        upperWickTopY = upperWick,
        lowerWickBottomY = lowerWick,
        bullishColor = bullish,
        bearishColor = if (bullish == null) null else !bullish,
        bodyHeightPixels = bodyHeight
    )

    @Test
    fun fewerThanTwelveCandlesAreNotAssessed() {
        val result = CandleVisualContextAnalyzer.assess(List(11) { candle(it, 100) })
        assertFalse(result.ready)
        assertEquals("НЕ ОПРЕДЕЛЕНО", result.direction)
    }

    @Test
    fun insufficientColorClassificationIsRejected() {
        val candles = List(12) { index ->
            candle(index, 100, bullish = if (index < 4) null else true)
        }
        val result = CandleVisualContextAnalyzer.assess(candles)
        assertFalse(result.ready)
        assertTrue(result.candleBalance.contains("неоднозначных"))
    }

    @Test
    fun risingSequenceIsReportedAsPreliminaryUpwardMovement() {
        val candles = List(16) { index -> candle(index, 180 - index * 4, bullish = true) }
        val result = CandleVisualContextAnalyzer.assess(candles)
        assertTrue(result.ready)
        assertEquals("ПРЕДВАРИТЕЛЬНО ВВЕРХ", result.direction)
        assertTrue(result.explanation.contains("не подтверждённые рыночные OHLC"))
    }

    @Test
    fun repeatedLongUpperWicksAreDescribedAsPossibleRejection() {
        val candles = List(12) { index ->
            candle(
                index = index,
                top = 120,
                bullish = index % 2 == 0,
                upperWick = if (index >= 9) 113 else null
            )
        }
        val result = CandleVisualContextAnalyzer.assess(candles)
        assertTrue(result.ready)
        assertTrue(result.wickBehavior.contains("верхних теней"))
    }
}
