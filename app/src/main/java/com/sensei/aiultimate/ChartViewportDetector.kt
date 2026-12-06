package com.sensei.aiultimate

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

data class ChartViewport(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val activeColumns: Int
)

/**
 * Conservative viewport estimate from distributed candle-colored pixels.
 * It deliberately returns null when evidence is sparse or resembles isolated UI controls.
 * Bounds are candidate chart coordinates, not proof that every pixel belongs to the plot.
 */
object ChartViewportDetector {
    fun detect(bitmap: Bitmap, step: Int = 1): ChartViewport? =
        detect(bitmap.width, bitmap.height, step) { x, y -> bitmap.getPixel(x, y) }

    internal fun detect(
        width: Int,
        height: Int,
        step: Int = 1,
        pixelAt: (Int, Int) -> Int
    ): ChartViewport? {
        if (width < 160 || height < 240) return null

        val scanLeft = (width * 0.06f).toInt()
        val scanRight = (width * 0.94f).toInt()
        val scanTop = (height * 0.08f).toInt()
        val scanBottom = (height * 0.84f).toInt()
        val stride = max(1, step)
        data class ActiveColumn(val x: Int, val minY: Int, val maxY: Int, val hits: Int)
        val active = mutableListOf<ActiveColumn>()

        var x = scanLeft
        while (x < scanRight) {
            var minY = scanBottom
            var maxY = scanTop
            var hits = 0
            var y = scanTop
            while (y < scanBottom) {
                val pixel = pixelAt(x, y)
                if (((pixel ushr 24) and 0xff) > 180) {
                    val r = (pixel ushr 16) and 0xff
                    val g = (pixel ushr 8) and 0xff
                    val b = pixel and 0xff
                    if (classifyCandlePixel(r, g, b) != CandlePixelColor.OTHER) {
                        hits++
                        minY = min(minY, y)
                        maxY = max(maxY, y)
                    }
                }
                y += stride
            }
            if (hits >= 3 && maxY - minY >= stride * 2) {
                active += ActiveColumn(x, minY, maxY, hits)
            }
            x += stride
        }

        // Require many separate x positions across a meaningful horizontal span.
        // This rejects a lone CALL/PUT button, badge, or isolated colored widget.
        if (active.size < 8) return null
        // A plot should contain several separated candle-like x clusters.
        // One broad colored button or banner is a single cluster and is rejected.
        var clusterCount = 0
        var previousX = Int.MIN_VALUE
        active.forEach { column ->
            if (previousX == Int.MIN_VALUE || column.x - previousX > stride * 3) clusterCount++
            previousX = column.x
        }
        if (clusterCount < 5) return null
        val xs = active.map { it.x }
        val left = percentile(xs, 0.03f)
        val right = percentile(xs, 0.97f) + stride
        if (right - left < width * 0.12f) return null

        val ys = active.flatMap { listOf(it.minY, it.maxY) }.sorted()
        val top = percentile(ys, 0.03f)
        val bottom = percentile(ys, 0.97f)
        if (bottom - top < height * 0.12f) return null

        // Reject highly concentrated activity: real chart candles should occupy
        // multiple columns and several price levels rather than one compact control.
        val totalHits = active.sumOf { it.hits }
        val meanHits = totalHits.toFloat() / active.size
        val denseColumns = active.count { it.hits > meanHits * 3.5f }
        if (denseColumns > active.size * 0.45f) return null

        val safeLeft = max(scanLeft, left - stride * 2)
        val safeRight = min(scanRight, right + stride * 2)
        val safeTop = max(scanTop, top - stride * 2)
        val safeBottom = min(scanBottom, bottom + stride * 2)
        if (safeRight <= safeLeft || safeBottom <= safeTop) return null

        return ChartViewport(safeLeft, safeTop, safeRight, safeBottom, active.size)
    }

    private fun percentile(sortedValues: List<Int>, fraction: Float): Int {
        if (sortedValues.isEmpty()) return 0
        val index = (fraction.coerceIn(0f, 1f) * (sortedValues.size - 1)).toInt()
        return sortedValues[index]
    }
}
