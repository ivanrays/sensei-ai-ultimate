package com.sensei.aiultimate

import kotlin.math.abs

/** A numeric price label detected on the chart's right-hand price axis. */
data class PriceAxisLabel(val y: Float, val price: Double)

/** Pixel-to-price mapping, valid only for a calibrated linear visible price axis. */
data class PriceAxisCalibration(
    val pricePerPixel: Double,
    val priceAtYZero: Double,
    val topY: Float,
    val bottomY: Float,
    val labelCount: Int,
    val maxResidual: Double
) {
    fun priceAt(y: Float): Double = priceAtYZero + pricePerPixel * y

    /** Convert calibration coordinates from a uniformly scaled OCR bitmap to source pixels. */
    fun toSourceCoordinates(scale: Float): PriceAxisCalibration? {
        if (!scale.isFinite() || scale <= 0f) return null
        return copy(
            pricePerPixel = pricePerPixel * scale,
            topY = topY / scale,
            bottomY = bottomY / scale
        )
    }
}

object PriceAxisCalibrator {
    /**
     * Fits price = intercept + slope * y using OCR labels.
     * Requires at least 3 distinct, monotonic labels and a small fit residual.
     * Irregular or logarithmic axes are rejected rather than assumed to be linear.
     */
    fun calibrate(labels: List<PriceAxisLabel>, maxResidualFraction: Double = 0.08): PriceAxisCalibration? {
        if (labels.size < 3 || maxResidualFraction !in 0.0..0.25) return null
        val finiteLabels = labels.filter { it.y.isFinite() && it.price.isFinite() }
            .sortedBy { it.y }
        if (finiteLabels.size < 3) return null

        // OCR bounding boxes for the same printed row can differ by a pixel or two.
        // Merge near-identical rows, but reject conflicting prices rather than averaging them.
        val rowClusters = mutableListOf<MutableList<PriceAxisLabel>>()
        finiteLabels.forEach { label ->
            val lastCluster = rowClusters.lastOrNull()
            if (lastCluster != null && label.y - lastCluster.first().y <= 2f) {
                lastCluster.add(label)
            } else {
                rowClusters.add(mutableListOf(label))
            }
        }
        if (rowClusters.any { cluster ->
                cluster.maxOf { it.price } - cluster.minOf { it.price } > 1e-9
            }) return null
        val points = rowClusters.map { cluster ->
            PriceAxisLabel(cluster.map { it.y }.average().toFloat(), cluster.first().price)
        }
        if (points.size < 3) return null

        val steps = points.zipWithNext { a, b -> b.price - a.price }
        if (steps.any { it == 0.0 } || !(steps.all { it > 0.0 } || steps.all { it < 0.0 })) return null

        val meanY = points.map { it.y.toDouble() }.average()
        val meanPrice = points.map { it.price }.average()
        val denominator = points.sumOf { (it.y - meanY) * (it.y - meanY) }
        if (denominator <= 0.0) return null
        val slope = points.sumOf { (it.y - meanY) * (it.price - meanPrice) } / denominator
        if (!slope.isFinite() || slope == 0.0) return null
        val intercept = meanPrice - slope * meanY
        val residuals = points.map { abs(it.price - (intercept + slope * it.y)) }
        val maxResidual = residuals.maxOrNull() ?: return null
        val priceSpan = abs(points.last().price - points.first().price)
        if (priceSpan <= 0.0 || maxResidual > priceSpan * maxResidualFraction) return null

        return PriceAxisCalibration(
            pricePerPixel = slope,
            priceAtYZero = intercept,
            topY = points.first().y,
            bottomY = points.last().y,
            labelCount = points.size,
            maxResidual = maxResidual
        )
    }
}
