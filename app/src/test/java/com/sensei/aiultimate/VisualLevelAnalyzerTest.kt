package com.sensei.aiultimate

import org.junit.Assert.assertTrue
import org.junit.Test

class VisualLevelAnalyzerTest {
    private fun candle(i: Int, low: Int, high: Int, bull: Boolean = true) = CandlePixelGeometry(
        centerX = i * 12, bodyTopY = high + 5, bodyBottomY = low - 5,
        upperWickTopY = high, lowerWickBottomY = low,
        bullishColor = bull, bearishColor = !bull, bodyHeightPixels = 10
    )

    @Test fun requiresEnoughCandles() {
        val result = VisualLevelAnalyzer.assess(List(4) { candle(it, 100, 50) })
        assertTrue(result.reaction.contains("НЕДОСТАТОЧНО"))
    }

    @Test fun identifiesRepeatedZones() {
        val data = listOf(candle(0,100,50), candle(1,101,51), candle(2,120,70),
            candle(3,99,49), candle(4,119,69), candle(5,102,52),
            candle(6,121,71), candle(7,100,50), candle(8,101,51))
        val result = VisualLevelAnalyzer.assess(data)
        assertTrue(result.supportTouches >= 2)
        assertTrue(result.resistanceTouches >= 2)
    }
}
