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
        assertTrue(result.spacingConsistency < 35)
    }

    @Test
    fun reportsUnclearWhenNoConfirmedSwingStructureExists() {
        val result = CandleSequenceAnalyzer.assess((1..12).map { candidate(it * 10) })
        assertFalse(result.accepted)
        assertTrue(result.marketTrend == MarketTrend.UNCLEAR)
    }
}
