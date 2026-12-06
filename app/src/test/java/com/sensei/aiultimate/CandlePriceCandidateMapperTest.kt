package com.sensei.aiultimate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandlePriceCandidateMapperTest {
    private val calibration = PriceAxisCalibration(
        pricePerPixel = -0.001,
        priceAtYZero = 2.0,
        topY = 100f,
        bottomY = 500f,
        labelCount = 5,
        maxResidual = 0.0001
    )

    @Test
    fun mapsCandleGeometryToPriceRangeWithoutInventingOpenClose() {
        val geometry = CandlePixelGeometry(
            centerX = 220,
            bodyTopY = 220,
            bodyBottomY = 260,
            upperWickTopY = 200,
            lowerWickBottomY = 280,
            bullishColor = true,
            bearishColor = null,
            bodyHeightPixels = 41
        )
        val result = CandlePriceCandidateMapper.map(listOf(geometry), calibration)
        assertEquals(1, result.size)
        assertEquals(1.8, result.single().estimatedHigh, 0.000001)
        assertEquals(1.72, result.single().estimatedLow, 0.000001)
        assertEquals(1.78, result.single().bodyTopPrice, 0.000001)
        assertEquals(1.74, result.single().bodyBottomPrice, 0.000001)
        assertTrue(result.single().bullishColor == true)
    }

    @Test
    fun rejectsGeometryOutsideCalibratedAxisInsteadOfExtrapolating() {
        val geometry = CandlePixelGeometry(
            centerX = 100,
            bodyTopY = 80,
            bodyBottomY = 120,
            upperWickTopY = 70,
            lowerWickBottomY = 130,
            bullishColor = null,
            bearishColor = null,
            bodyHeightPixels = 41
        )
        assertTrue(CandlePriceCandidateMapper.map(listOf(geometry), calibration).isEmpty())
    }

    @Test
    fun rejectsCalibrationWithInsufficientLabels() {
        val invalid = calibration.copy(labelCount = 2)
        val geometry = CandlePixelGeometry(
            centerX = 220, bodyTopY = 220, bodyBottomY = 260,
            upperWickTopY = 200, lowerWickBottomY = 280,
            bullishColor = true, bearishColor = null, bodyHeightPixels = 41
        )
        assertTrue(CandlePriceCandidateMapper.map(listOf(geometry), invalid).isEmpty())
    }

    @Test
    fun rejectsNonFiniteCalibration() {
        val invalid = calibration.copy(pricePerPixel = Double.NaN)
        val geometry = CandlePixelGeometry(
            centerX = 220, bodyTopY = 220, bodyBottomY = 260,
            upperWickTopY = 200, lowerWickBottomY = 280,
            bullishColor = true, bearishColor = null, bodyHeightPixels = 41
        )
        assertTrue(CandlePriceCandidateMapper.map(listOf(geometry), invalid).isEmpty())
    }

    @Test
    fun rejectsMalformedBodyGeometry() {
        val geometry = CandlePixelGeometry(
            centerX = 220,
            bodyTopY = 260,
            bodyBottomY = 220,
            upperWickTopY = 200,
            lowerWickBottomY = 280,
            bullishColor = true,
            bearishColor = null,
            bodyHeightPixels = 41
        )
        assertTrue(CandlePriceCandidateMapper.map(listOf(geometry), calibration).isEmpty())
    }

    @Test
    fun rejectsConflictingCandleColors() {
        val geometry = CandlePixelGeometry(
            centerX = 220,
            bodyTopY = 220,
            bodyBottomY = 260,
            upperWickTopY = 200,
            lowerWickBottomY = 280,
            bullishColor = true,
            bearishColor = true,
            bodyHeightPixels = 41
        )
        assertTrue(CandlePriceCandidateMapper.map(listOf(geometry), calibration).isEmpty())
    }

    @Test
    fun rejectsWickEndpointInsideCandleBody() {
        val geometry = CandlePixelGeometry(
            centerX = 220,
            bodyTopY = 220,
            bodyBottomY = 260,
            upperWickTopY = 230,
            lowerWickBottomY = 280,
            bullishColor = true,
            bearishColor = null,
            bodyHeightPixels = 41
        )
        assertTrue(CandlePriceCandidateMapper.map(listOf(geometry), calibration).isEmpty())
    }

}
