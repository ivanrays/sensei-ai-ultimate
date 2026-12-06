package com.sensei.aiultimate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PriceAxisCalibratorTest {
    @Test
    fun calibratesLinearPriceAxisFromThreeLabels() {
        val result = PriceAxisCalibrator.calibrate(
            listOf(
                PriceAxisLabel(100f, 1.1000),
                PriceAxisLabel(200f, 1.0900),
                PriceAxisLabel(300f, 1.0800)
            )
        )
        requireNotNull(result)
        assertEquals(-0.0001, result.pricePerPixel, 0.000000001)
        assertEquals(1.11, result.priceAt(0f), 0.0000001)
        assertEquals(1.085, result.priceAt(250f), 0.0000001)
    }

    @Test
    fun refusesConflictingPricesAtTheSamePixelRow() {
        assertNull(
            PriceAxisCalibrator.calibrate(
                listOf(
                    PriceAxisLabel(100f, 1.1000),
                    PriceAxisLabel(100f, 1.0900),
                    PriceAxisLabel(200f, 1.0800),
                    PriceAxisLabel(300f, 1.0700)
                )
            )
        )
    }

    @Test
    fun acceptsIdenticalDuplicateOcrRowsWithoutDoubleWeighting() {
        val result = PriceAxisCalibrator.calibrate(
            listOf(
                PriceAxisLabel(100f, 1.1000),
                PriceAxisLabel(100f, 1.1000),
                PriceAxisLabel(200f, 1.0900),
                PriceAxisLabel(300f, 1.0800)
            )
        )
        requireNotNull(result)
        assertEquals(3, result.labelCount)
        assertEquals(-0.0001, result.pricePerPixel, 0.000000001)
    }

    @Test
    fun refusesConflictingPricesOnNearlyIdenticalOcrRows() {
        assertNull(
            PriceAxisCalibrator.calibrate(
                listOf(
                    PriceAxisLabel(100f, 1.1000),
                    PriceAxisLabel(101f, 1.0900),
                    PriceAxisLabel(200f, 1.0800),
                    PriceAxisLabel(300f, 1.0700)
                )
            )
        )
    }

    @Test
    fun mergesIdenticalPricesOnNearlyIdenticalOcrRows() {
        val result = PriceAxisCalibrator.calibrate(
            listOf(
                PriceAxisLabel(100f, 1.1000),
                PriceAxisLabel(101f, 1.1000),
                PriceAxisLabel(200f, 1.0900),
                PriceAxisLabel(300f, 1.0800)
            )
        )
        requireNotNull(result)
        assertEquals(3, result.labelCount)
        assertEquals(-0.0001, result.pricePerPixel, 0.000000001)
    }

    @Test
    fun refusesLessThanThreeLabels() {
        assertNull(
            PriceAxisCalibrator.calibrate(
                listOf(PriceAxisLabel(100f, 1.1), PriceAxisLabel(200f, 1.09))
            )
        )
    }

    @Test
    fun refusesNonMonotonicPriceLabels() {
        assertNull(
            PriceAxisCalibrator.calibrate(
                listOf(
                    PriceAxisLabel(100f, 1.1),
                    PriceAxisLabel(200f, 1.09),
                    PriceAxisLabel(300f, 1.095)
                )
            )
        )
    }

    @Test
    fun refusesInconsistentAxisLabels() {
        assertNull(
            PriceAxisCalibrator.calibrate(
                listOf(
                    PriceAxisLabel(100f, 1.1),
                    PriceAxisLabel(200f, 1.09),
                    PriceAxisLabel(300f, 1.075)
                ),
                maxResidualFraction = 0.01
            )
        )
    }
    @Test
    fun convertsScaledOcrCoordinatesBackToSourcePixels() {
        val calibrated = PriceAxisCalibrator.calibrate(
            listOf(
                PriceAxisLabel(50f, 1.1000),
                PriceAxisLabel(100f, 1.0900),
                PriceAxisLabel(150f, 1.0800)
            )
        )
        requireNotNull(calibrated)
        val source = calibrated.toSourceCoordinates(0.5f)
        requireNotNull(source)
        assertEquals(100f, source.topY, 0.001f)
        assertEquals(300f, source.bottomY, 0.001f)
        assertEquals(-0.0001, source.pricePerPixel, 0.000000001)
    }

}
