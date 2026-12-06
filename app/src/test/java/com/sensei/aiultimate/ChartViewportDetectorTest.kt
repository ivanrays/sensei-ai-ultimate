package com.sensei.aiultimate

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ChartViewportDetectorTest {
    private val background = 0xff14161c.toInt()
    private val red = 0xffdc373c.toInt()
    private val green = 0xff14be6e.toInt()

    @Test
    fun rejectsUniformScreenWithoutCandleColorEvidence() {
        val viewport = ChartViewportDetector.detect(480, 800) { _, _ -> background }
        assertNull(viewport)
    }

    @Test
    fun rejectsSingleColoredButtonLikeRegion() {
        val viewport = ChartViewportDetector.detect(480, 800) { x, y ->
            if (x in 350..410 && y in 500..560) red else background
        }
        assertNull(viewport)
    }

    @Test
    fun detectsDistributedCandleLikePixelsAcrossPlot() {
        val viewport = ChartViewportDetector.detect(480, 800) { x, y ->
            var result = background
            for (index in 0 until 18) {
                val candleX = 70 + index * 18
                val top = 220 + (index % 5) * 18
                val bottom = top + 32 + (index % 3) * 8
                if (x in candleX..candleX + 5 && y in top..bottom) {
                    result = if (index % 2 == 0) green else red
                    break
                }
            }
            result
        }
        assertNotNull(viewport)
        assert(viewport!!.right > viewport.left)
        assert(viewport.bottom > viewport.top)
    }
}
