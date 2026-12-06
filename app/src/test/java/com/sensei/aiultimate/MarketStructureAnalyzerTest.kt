package com.sensei.aiultimate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MarketStructureAnalyzerTest {
    @Test
    fun insufficientCandlesReturnUnclearStructure() {
        val result = MarketStructureAnalyzer.analyze(
            listOf(Candle(1.0, 1.2, 0.9, 1.1))
        )
        assertEquals(MarketTrend.UNCLEAR, result.trend)
        assertNull(result.support)
        assertNull(result.resistance)
    }

    @Test
    fun insufficientCandlesNeverProduceExpiry() {
        val result = MarketStructureAnalyzer.suggestExpiry(
            listOf(Candle(1.0, 1.2, 0.9, 1.1)),
            60
        )
        assertNull(result.seconds)
    }

    @Test
    fun invalidOhlcIsRejected() {
        val invalid = Candle(open = 1.0, high = 0.8, low = 0.7, close = 1.1)
        assertFalse(invalid.isValid())
        val result = MarketStructureAnalyzer.analyze(List(20) { invalid })
        assertEquals(MarketTrend.UNCLEAR, result.trend)
    }

    @Test
    fun unsupportedTimeframeNeverProducesExpiry() {
        val candles = List(50) { i ->
            val base = 1.0 + i * 0.001
            Candle(base, base + 0.002, base - 0.001, base + 0.001)
        }
        assertNull(MarketStructureAnalyzer.suggestExpiry(candles, 120).seconds)
    }
}
