package com.sensei.aiultimate

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ChartViewportDetectorTest {
    @Test
    fun rejectsUniformScreenWithoutCandleColorEvidence() {
        val bitmap = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(20, 22, 28))
        assertNull(ChartViewportDetector.detect(bitmap))
        bitmap.recycle()
    }

    @Test
    fun rejectsSingleColoredButtonLikeRegion() {
        val bitmap = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(20, 22, 28))
        for (x in 350..410) for (y in 500..560) bitmap.setPixel(x, y, Color.rgb(220, 40, 40))
        assertNull(ChartViewportDetector.detect(bitmap))
        bitmap.recycle()
    }

    @Test
    fun detectsDistributedCandleLikePixelsAcrossPlot() {
        val bitmap = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(20, 22, 28))
        for (index in 0 until 18) {
            val x = 70 + index * 18
            val top = 220 + (index % 5) * 18
            val bottom = top + 32 + (index % 3) * 8
            val color = if (index % 2 == 0) Color.rgb(20, 190, 110) else Color.rgb(220, 55, 60)
            for (cx in x..x + 5) for (y in top..bottom) bitmap.setPixel(cx, y, color)
        }
        val viewport = ChartViewportDetector.detect(bitmap)
        assertNotNull(viewport)
        assert(viewport!!.right > viewport.left)
        assert(viewport.bottom > viewport.top)
        bitmap.recycle()
    }
}
