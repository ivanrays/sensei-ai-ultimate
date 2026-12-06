package com.sensei.aiultimate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandlePatternAnalyzerTest {
    private fun candle(x: Int, top: Int, bottom: Int, bull: Boolean, upper: Int? = null, lower: Int? = null) =
        CandlePixelGeometry(
            centerX = x,
            bodyTopY = top,
            bodyBottomY = bottom,
            upperWickTopY = upper,
            lowerWickBottomY = lower,
            bullishColor = bull,
            bearishColor = !bull,
            bodyHeightPixels = bottom - top + 1
        )

    @Test fun detectsBullishEngulfingFromBodyGeometry() {
        val result = CandlePatternAnalyzer.assess(listOf(
            candle(10, 20, 40, true),
            candle(20, 25, 45, false),
            candle(30, 18, 50, true)
        ))
        assertTrue(result.pattern.contains("БЫЧЬЕ ПОГЛОЩЕНИЕ"))
    }

    @Test fun detectsBearishEngulfingFromBodyGeometry() {
        val result = CandlePatternAnalyzer.assess(listOf(
            candle(10, 20, 40, false),
            candle(20, 25, 45, true),
            candle(30, 18, 50, false)
        ))
        assertTrue(result.pattern.contains("МЕДВЕЖЬЕ ПОГЛОЩЕНИЕ"))
    }

    @Test fun rejectsShortSequence() {
        val result = CandlePatternAnalyzer.assess(listOf(candle(10, 20, 40, true)))
        assertEquals("НЕДОСТАТОЧНО ДАННЫХ", result.pattern)
    }

    @Test fun recognizesDojiAsUncertainty() {
        val result = CandlePatternAnalyzer.assess(listOf(
            candle(10, 20, 40, true),
            candle(20, 20, 40, false),
            candle(30, 29, 31, true, upper = 10, lower = 50)
        ))
        assertTrue(result.pattern.contains("DOJI"))
    }
}
