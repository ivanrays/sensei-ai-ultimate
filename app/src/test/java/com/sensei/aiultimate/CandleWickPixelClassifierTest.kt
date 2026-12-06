package com.sensei.aiultimate

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleWickPixelClassifierTest {
    @Test
    fun classifiesClearlyDominantGreenOrRedCandleColor() {
        assertTrue(dominantCandleColor(10, 20) == CandlePixelColor.GREEN)
        assertTrue(dominantCandleColor(20, 10) == CandlePixelColor.RED)
    }

    @Test
    fun rejectsMixedColorCandidateInsteadOfGuessingDirection() {
        assertTrue(dominantCandleColor(100, 110) == CandlePixelColor.OTHER)
        assertTrue(dominantCandleColor(0, 0) == CandlePixelColor.OTHER)
    }

    @Test
    fun rejectsInvalidDominanceRatio() {
        assertTrue(dominantCandleColor(10, 20, ratio = 1.0) == CandlePixelColor.OTHER)
    }

    @Test
    fun acceptsNarrowNeutralRunCrossingCandleCenter() {
        assertTrue(isNarrowCenteredWick(centerIsNeutral = true, neutralHits = 2, radius = 2))
    }

    @Test
    fun rejectsWideHorizontalGridLine() {
        assertFalse(isNarrowCenteredWick(centerIsNeutral = true, neutralHits = 5, radius = 2))
    }

    @Test
    fun rejectsNeutralPixelsThatDoNotCrossCandleCenter() {
        assertFalse(isNarrowCenteredWick(centerIsNeutral = false, neutralHits = 2, radius = 2))
    }

    @Test
    fun rejectsEmptyPixelRun() {
        assertFalse(isNarrowCenteredWick(centerIsNeutral = false, neutralHits = 0, radius = 2))
    }
    @Test
    fun acceptsNarrowWickUsingCandleBodyColor() {
        assertTrue(isNarrowCandleWick(centerMatchesCandle = true, candleColorHits = 2, radius = 2))
    }

    @Test
    fun rejectsColoredPixelsNotCrossingCenter() {
        assertFalse(isNarrowCandleWick(centerMatchesCandle = false, candleColorHits = 2, radius = 2))
    }

    @Test
    fun rejectsWideColoredGridOrPanelLine() {
        assertFalse(isNarrowCandleWick(centerMatchesCandle = true, candleColorHits = 5, radius = 2))
    }
}
