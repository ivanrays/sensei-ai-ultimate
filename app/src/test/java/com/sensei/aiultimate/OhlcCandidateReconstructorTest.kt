package com.sensei.aiultimate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OhlcCandidateReconstructorTest {
    private fun candidate(x: Int, bullish: Boolean = true, bothWicks: Boolean = true) =
        CandlePriceCandidate(
            centerX = x,
            bodyTopPrice = 1.80,
            bodyBottomPrice = 1.75,
            estimatedHigh = 1.82,
            estimatedLow = 1.73,
            bullishColor = bullish.takeIf { it },
            bearishColor = (!bullish).takeIf { it },
            upperWickDetected = bothWicks,
            lowerWickDetected = bothWicks
        )

    @Test
    fun reconstructsOnlyWhenAtLeastFiveCandidatesPassStrictChecks() {
        val result = OhlcCandidateReconstructor.reconstruct((1..5).map { candidate(it * 10) })
        assertTrue(result.readyForAnalysis)
        assertEquals(5, result.candles.size)
        assertEquals(1.75, result.candles.first().open, 0.000001)
        assertEquals(1.80, result.candles.first().close, 0.000001)
        assertTrue(result.candles.first().isValid())
    }

    @Test
    fun rejectsCandlesWithoutBothDetectedWicks() {
        val result = OhlcCandidateReconstructor.reconstruct(
            (1..5).map { candidate(it * 10, bothWicks = it != 3) }
        )
        assertFalse(result.readyForAnalysis)
        assertTrue(result.candles.isEmpty())
        assertEquals(1, result.rejected)
    }

    @Test
    fun rejectsAmbiguousColorAndDuplicateCoordinates() {
        val ambiguous = candidate(10).copy(bullishColor = null, bearishColor = null)
        val ambiguousResult = OhlcCandidateReconstructor.reconstruct(
            listOf(ambiguous) + (2..5).map { candidate(it * 10) }
        )
        assertFalse(ambiguousResult.readyForAnalysis)

        val duplicateResult = OhlcCandidateReconstructor.reconstruct(
            listOf(candidate(10), candidate(10)) + (2..4).map { candidate(it * 10) }
        )
        assertFalse(duplicateResult.readyForAnalysis)
    }
}
