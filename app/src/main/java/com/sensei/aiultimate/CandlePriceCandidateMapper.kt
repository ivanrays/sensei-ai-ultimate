package com.sensei.aiultimate

/**
 * Price-mapped visual candidate. This is deliberately not an OHLC Candle:
 * body open/close and wick endpoints still need independent visual validation.
 */
data class CandlePriceCandidate(
    val centerX: Int,
    val bodyTopPrice: Double,
    val bodyBottomPrice: Double,
    val estimatedHigh: Double,
    val estimatedLow: Double,
    val bullishColor: Boolean?,
    val bearishColor: Boolean?,
    val upperWickDetected: Boolean,
    val lowerWickDetected: Boolean
)

object CandlePriceCandidateMapper {
    fun map(
        geometry: List<CandlePixelGeometry>,
        calibration: PriceAxisCalibration
    ): List<CandlePriceCandidate> {
        if (geometry.isEmpty()) return emptyList()
        return geometry.mapNotNull { candle ->
            // Reject malformed pixel geometry before converting it into prices.
            if (candle.centerX < 0 ||
                candle.bodyTopY < 0 ||
                candle.bodyBottomY <= candle.bodyTopY ||
                candle.bodyHeightPixels <= 0 ||
                candle.bodyBottomY - candle.bodyTopY + 1 != candle.bodyHeightPixels ||
                (candle.bullishColor == true && candle.bearishColor == true)
            ) return@mapNotNull null
            val upperWick = candle.upperWickTopY
            val lowerWick = candle.lowerWickBottomY
            if ((upperWick != null && upperWick >= candle.bodyTopY) ||
                (lowerWick != null && lowerWick <= candle.bodyBottomY)
            ) return@mapNotNull null
            val top = upperWick ?: candle.bodyTopY
            val bottom = lowerWick ?: candle.bodyBottomY

            // Do not extrapolate beyond the calibrated visible price-axis labels.
            if (top < calibration.topY || bottom > calibration.bottomY ||
                candle.bodyTopY < calibration.topY || candle.bodyBottomY > calibration.bottomY
            ) return@mapNotNull null

            val bodyTopPrice = calibration.priceAt(candle.bodyTopY.toFloat())
            val bodyBottomPrice = calibration.priceAt(candle.bodyBottomY.toFloat())
            val endpointA = calibration.priceAt(top.toFloat())
            val endpointB = calibration.priceAt(bottom.toFloat())
            val high = maxOf(endpointA, endpointB)
            val low = minOf(endpointA, endpointB)
            if (!listOf(bodyTopPrice, bodyBottomPrice, high, low).all { it.isFinite() } ||
                high <= low
            ) return@mapNotNull null

            CandlePriceCandidate(
                centerX = candle.centerX,
                bodyTopPrice = bodyTopPrice,
                bodyBottomPrice = bodyBottomPrice,
                estimatedHigh = high,
                estimatedLow = low,
                bullishColor = candle.bullishColor,
                bearishColor = candle.bearishColor,
                upperWickDetected = candle.upperWickTopY != null,
                lowerWickDetected = candle.lowerWickBottomY != null
            )
        }
    }
}
