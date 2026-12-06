package com.sensei.aiultimate

import org.junit.Assert.assertEquals
import org.junit.Test

class CandlePixelColorClassifierTest {
    @Test
    fun classifiesStrongRedCandlePixel() {
        assertEquals(CandlePixelColor.RED, classifyCandlePixel(220, 55, 45))
    }

    @Test
    fun classifiesStrongGreenCandlePixel() {
        assertEquals(CandlePixelColor.GREEN, classifyCandlePixel(45, 205, 70))
    }

    @Test
    fun rejectsNeutralGrayPixel() {
        assertEquals(CandlePixelColor.OTHER, classifyCandlePixel(150, 150, 150))
    }

    @Test
    fun rejectsWeakSaturatedColorBelowBrightnessThreshold() {
        assertEquals(CandlePixelColor.OTHER, classifyCandlePixel(120, 20, 20))
    }
}
