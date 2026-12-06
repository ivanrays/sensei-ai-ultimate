package com.sensei.aiultimate

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleWickPixelClassifierTest {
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
