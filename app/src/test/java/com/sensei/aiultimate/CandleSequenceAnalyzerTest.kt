package com.sensei.aiultimate

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleSequenceAnalyzerTest {
    private fun candidate(x: Int) = CandlePriceCandidate(
        centerX = x,
        bodyTopPrice = 1.80,
        bodyBottomPrice = 1.75,
        estimatedHigh = 1.82,
        estimatedLow = 1.73,
        bullishColor = true,
        bearishColor = null,
        upperWickDetected = true,
        lowerWickDetected = true
    )

    @Test
    fun refusesToClassifyFewerThanTwelveCandles() {
        val result = CandleSequenceAnalyzer.assess((1..11).map { candidate(it * 10) })
        assertFalse(result.accepted)
        assertTrue(result.marketTrend == MarketTrend.UNCLEAR)
        assertTrue(result.notes.any { it.contains("12") })
    }

    @Test
    fun refusesHighlyIrregularHorizontalSpacing() {
        val xs = listOf(10, 20, 30, 40, 50, 150, 160, 170, 180, 190, 290, 300)
        val result = CandleSequenceAnalyzer.assess(xs.map { candidate(it) })
        assertFalse(result.accepted)
        assertTrue(result.spacingConsistency < 55)
    }

    @Test
    fun reportsUnclearWhenNoConfirmedSwingStructureExists() {
        val result = CandleSequenceAnalyzer.assess((1..12).map { candidate(it * 10) })
        assertFalse(result.accepted)
        assertTrue(result.marketTrend == MarketTrend.UNCLEAR)
    }
    @Test
    fun recognizesHigherHighsAndHigherLowsFromAValidatedRisingSequence() {
        val closes = listOf(10.0, 11.0, 13.0, 12.0, 11.0, 14.0, 13.0, 12.0,
            15.0, 14.0, 13.0, 16.0, 15.0, 14.0, 17.0, 16.0, 15.0, 18.0, 17.0, 16.0)
        val sequence = closes.mapIndexed { index, close ->
            candidate((index + 1) * 10).copy(
                bodyTopPrice = close,
                bodyBottomPrice = close - 0.5,
                estimatedHigh = close + 0.2,
                estimatedLow = close - 0.7
            )
        }
        val result = CandleSequenceAnalyzer.assess(sequence)
        assertTrue(result.accepted)
        assertTrue(result.marketTrend == MarketTrend.UPTREND)
        assertTrue(result.swingHighCount >= 2)
        assertTrue(result.swingLowCount >= 2)
    }

}
