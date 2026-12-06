package com.sensei.aiultimate

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class CandlePixelGeometry(
    val centerX: Int,
    val bodyTopY: Int,
    val bodyBottomY: Int,
    val upperWickTopY: Int?,
    val lowerWickBottomY: Int?,
    val bullishColor: Boolean?,
    val bearishColor: Boolean?,
    val bodyHeightPixels: Int
)

data class CandleVisionResult(
    val detected: Int,
    val bullish: Int,
    val bearish: Int,
    val confidence: Int,
    val message: String,
    val chartTop: Int = 0,
    val chartBottom: Int = 0,
    val medianBodyHeight: Int = 0,
    val spacingConsistency: Int = 0,
    val candlesWithUpperWick: Int = 0,
    val candlesWithLowerWick: Int = 0,
    val medianUpperWickHeight: Int = 0,
    val medianLowerWickHeight: Int = 0,
    val wickConfidence: Int = 0,
    val candleGeometry: List<CandlePixelGeometry> = emptyList()
)

/**
 * Screenshot geometry only. It never turns screen coordinates into market prices.
 * OHLC requires a separately calibrated price axis and verified candle boundaries.
 */
internal fun isNarrowCenteredWick(centerIsNeutral: Boolean, neutralHits: Int, radius: Int): Boolean =
    centerIsNeutral && neutralHits in 1..(radius + 1)

/** A colored candle wick must stay narrow and include its center pixel. */
internal fun isNarrowCandleWick(centerMatchesCandle: Boolean, candleColorHits: Int, radius: Int): Boolean =
    centerMatchesCandle && candleColorHits in 1..(radius + 1)

internal enum class CandlePixelColor { RED, GREEN, OTHER }

/**
 * A candle body must have a clearly dominant direction color.
 * Mixed red/green UI widgets and overlapping marks are rejected instead of guessed.
 */
internal fun dominantCandleColor(redPixels: Int, greenPixels: Int, ratio: Double = 1.35): CandlePixelColor {
    if (redPixels < 0 || greenPixels < 0 || !ratio.isFinite() || ratio <= 1.0) {
        return CandlePixelColor.OTHER
    }
    return when {
        greenPixels > 0 && greenPixels.toDouble() >= redPixels * ratio -> CandlePixelColor.GREEN
        redPixels > 0 && redPixels.toDouble() >= greenPixels * ratio -> CandlePixelColor.RED
        else -> CandlePixelColor.OTHER
    }
}

/** Shared RGB thresholds keep column scanning and body-boundary detection consistent. */
internal fun classifyCandlePixel(r: Int, g: Int, b: Int): CandlePixelColor = when {
    r >= 125 && r > g * 1.28 && r > b * 1.18 -> CandlePixelColor.RED
    g >= 115 && g > r * 1.18 && g > b * 1.08 -> CandlePixelColor.GREEN
    else -> CandlePixelColor.OTHER
}

object CandleVisionAnalyzer {
    fun inspect(bitmap: Bitmap): CandleVisionResult {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 160 || height < 240) {
            return CandleVisionResult(0, 0, 0, 0, "экран слишком мал для поиска свечей")
        }

        val step = max(1, min(width, height) / 480)
        val viewport = ChartViewportDetector.detect(bitmap, step)
        if (viewport == null) {
            return CandleVisionResult(
                0, 0, 0, 0,
                "область графика не определена: недостаточно распределённых свечных цветовых признаков; анализ остановлен",
                (height * 0.10f).toInt(), (height * 0.82f).toInt()
            )
        }
        val left = viewport.left
        val right = viewport.right
        val top = viewport.top
        val bottom = viewport.bottom
        val active = mutableListOf<Column>()

        var x = left
        while (x < right) {
            var red = 0
            var green = 0
            var minY = bottom
            var maxY = top
            var y = top
            while (y < bottom) {
                val color = bitmap.getPixel(x, y)
                val a = (color ushr 24) and 0xff
                val r = (color ushr 16) and 0xff
                val g = (color ushr 8) and 0xff
                val b = color and 0xff
                if (a > 180) {
                    when (classifyCandlePixel(r, g, b)) {
                        CandlePixelColor.RED -> {
                            red++
                            minY = min(minY, y)
                            maxY = max(maxY, y)
                        }
                        CandlePixelColor.GREEN -> {
                            green++
                            minY = min(minY, y)
                            maxY = max(maxY, y)
                        }
                        CandlePixelColor.OTHER -> Unit
                    }
                }
                y += step
            }
            if (red + green >= 3 && maxY - minY >= step * 2) {
                active.add(Column(x, red, green, minY, maxY))
            }
            x += step
        }

        if (active.isEmpty()) {
            return CandleVisionResult(0, 0, 0, 0,
                "цветные свечные тела не найдены в области поиска", top, bottom)
        }

        val groups = mutableListOf<MutableList<Column>>()
        active.forEach { col ->
            val last = groups.lastOrNull()
            if (last == null || col.x - last.last().x > step * 3) groups.add(mutableListOf(col))
            else last.add(col)
        }

        val candidates = groups.mapNotNull { group ->
            val span = group.last().x - group.first().x + step
            val red = group.sumOf { it.red }
            val green = group.sumOf { it.green }
            // Separate the broad candle body from narrow colored wick pixels.
            // A body row must contain color across a meaningful fraction of the candle width.
            val bodyBounds = detectBodyBounds(bitmap, group, step, top, bottom)
            val bodyTop = bodyBounds?.first ?: return@mapNotNull null
            val bodyBottom = bodyBounds.second
            val bodyHeight = bodyBottom - bodyTop + 1
            val maxAllowedWidth = max(step * 14, width / 28)
            if (span < step * 2 || span > maxAllowedWidth ||
                red + green < 6 || bodyHeight < step * 3) null
            else BodyCandidate(
                centerX = (group.first().x + group.last().x) / 2,
                top = bodyTop,
                bottom = bodyBottom,
                height = bodyHeight,
                redPixels = red,
                greenPixels = green
            )
        }

        if (candidates.isEmpty()) {
            return CandleVisionResult(0, 0, 0, 0,
                "цветные элементы найдены, но не прошли геометрическую проверку свечного тела",
                top, bottom)
        }

        var bullish = 0
        var bearish = 0
        candidates.forEach { c ->
            when {
                dominantCandleColor(c.redPixels, c.greenPixels) == CandlePixelColor.GREEN -> bullish++
                dominantCandleColor(c.redPixels, c.greenPixels) == CandlePixelColor.RED -> bearish++
            }
        }
        val confidence = ((bullish + bearish).toFloat() / candidates.size * 100).toInt()
        val medianBody = median(candidates.map { it.height })
        val gaps = candidates.zipWithNext { a, b -> b.centerX - a.centerX }.filter { it > 0 }
        val spacing = if (gaps.size < 2) 0 else {
            val mean = gaps.average()
            val deviation = gaps.map { abs(it - mean) }.average()
            (100.0 * (1.0 - deviation / mean.coerceAtLeast(1.0))).toInt().coerceIn(0, 100)
        }

        // A wick candidate must be a short vertical run of neutral pixels immediately
        // adjacent to a colored body. Single-pixel horizontal grid lines are rejected.
        val wickMeasures = candidates.map { candidate ->
            measureWicks(bitmap, candidate, step, top, bottom)
        }
        val upper = wickMeasures.mapNotNull { it.first.takeIf { value -> value > 0 } }
        val lower = wickMeasures.mapNotNull { it.second.takeIf { value -> value > 0 } }
        val wickDetected = upper.size + lower.size
        val wickConfidence = if (candidates.size == 0) 0
            else (100f * wickDetected / (candidates.size * 2)).toInt().coerceIn(0, 100)

        // Preserve per-candidate pixel coordinates for later price-axis mapping.
        // These are candidate boundaries, not verified open/high/low/close values.
        val candleGeometry = candidates.mapIndexed { index, candidate ->
            val upperLength = wickMeasures[index].first
            val lowerLength = wickMeasures[index].second
            CandlePixelGeometry(
                centerX = candidate.centerX,
                bodyTopY = candidate.top,
                bodyBottomY = candidate.bottom,
                upperWickTopY = if (upperLength > 0) candidate.top - upperLength else null,
                lowerWickBottomY = if (lowerLength > 0) candidate.bottom + lowerLength else null,
                bullishColor = (dominantCandleColor(candidate.redPixels, candidate.greenPixels) == CandlePixelColor.GREEN).takeIf { it },
                bearishColor = (dominantCandleColor(candidate.redPixels, candidate.greenPixels) == CandlePixelColor.RED).takeIf { it },
                bodyHeightPixels = candidate.height
            )
        }

        val message = buildString {
            append("область графика автоопределена: x=${left}..${right}, y=${top}..${bottom}; ")
            append("кандидаты тел: ${candidates.size} (зелёных ${bullish}, красных ${bearish}); ")
            append("медиана тела ${medianBody}px, шаг свечей ${spacing}%; ")
            append("кандидаты теней: верхних ${upper.size}, нижних ${lower.size}; ")
            append("медиана верхней тени ${upper.takeIf { it.isNotEmpty() }?.let(::median) ?: 0}px, ")
            append("нижней ${lower.takeIf { it.isNotEmpty() }?.let(::median) ?: 0}px; ")
            append("уверенность геометрии теней ${wickConfidence}%. ")
            if (candidates.size < 5 || confidence < 60 || wickConfidence < 25) {
                append("Качество распознавания недостаточно; OHLC не извлечён.")
            } else {
                append("Это только геометрия пикселей; OHLC и цены ещё не восстановлены.")
            }
        }

        return CandleVisionResult(
            detected = candidates.size,
            bullish = bullish,
            bearish = bearish,
            confidence = confidence,
            message = message,
            chartTop = top,
            chartBottom = bottom,
            medianBodyHeight = medianBody,
            spacingConsistency = spacing,
            candlesWithUpperWick = upper.size,
            candlesWithLowerWick = lower.size,
            medianUpperWickHeight = upper.takeIf { it.isNotEmpty() }?.let(::median) ?: 0,
            medianLowerWickHeight = lower.takeIf { it.isNotEmpty() }?.let(::median) ?: 0,
            wickConfidence = wickConfidence,
            candleGeometry = candleGeometry
        )
    }

    private fun detectBodyBounds(
        bitmap: Bitmap,
        group: List<Column>,
        step: Int,
        chartTop: Int,
        chartBottom: Int
    ): Pair<Int, Int>? {
        if (group.size < 2) return null
        val requiredSupport = max(2, kotlin.math.ceil(group.size * 0.35).toInt())
        val runs = mutableListOf<Pair<Int, Int>>()
        var runStart = -1
        var previousY = -1
        var y = chartTop
        while (y < chartBottom) {
            var support = 0
            group.forEach { column ->
                val color = bitmap.getPixel(column.x, y)
                val r = (color ushr 16) and 0xff
                val g = (color ushr 8) and 0xff
                val b = color and 0xff
                if (classifyCandlePixel(r, g, b) != CandlePixelColor.OTHER) support++
            }
            if (support >= requiredSupport) {
                if (runStart < 0 || y - previousY > step * 2) {
                    if (runStart >= 0) runs += runStart to previousY
                    runStart = y
                }
                previousY = y
            } else if (runStart >= 0 && y - previousY > step * 2) {
                runs += runStart to previousY
                runStart = -1
                previousY = -1
            }
            y += step
        }
        if (runStart >= 0) runs += runStart to previousY
        val best = runs.maxByOrNull { it.second - it.first } ?: return null
        return best.takeIf { it.second - it.first >= step * 2 }
    }

    private fun measureWicks(
        bitmap: Bitmap,
        candle: BodyCandidate,
        step: Int,
        chartTop: Int,
        chartBottom: Int
    ): Pair<Int, Int> {
        val radius = max(1, step * 2)
        val expectedColor = dominantCandleColor(candle.redPixels, candle.greenPixels)
        if (expectedColor == CandlePixelColor.OTHER) return 0 to 0
        val upper = findWickVerticalRun(
            bitmap, candle.centerX, candle.top - 1, -1,
            radius, max(chartTop, candle.top - 80 * step), expectedColor
        )
        val lower = findWickVerticalRun(
            bitmap, candle.centerX, candle.bottom + 1, 1,
            radius, min(chartBottom, candle.bottom + 80 * step), expectedColor
        )
        return upper to lower
    }

    private fun findWickVerticalRun(
        bitmap: Bitmap,
        centerX: Int,
        startY: Int,
        direction: Int,
        radius: Int,
        limitY: Int,
        expectedColor: CandlePixelColor
    ): Int {
        val width = bitmap.width
        val height = bitmap.height
        var run = 0
        var bestRun = 0
        var y = startY
        var scanned = 0
        while (if (direction < 0) y >= limitY else y <= limitY) {
            var neutralHits = 0
            var candleColorHits = 0
            var centerIsNeutral = false
            var centerMatchesCandle = false
            for (dx in -radius..radius) {
                val x = centerX + dx
                if (x !in 1 until width || y !in 1 until height) continue
                val color = bitmap.getPixel(x, y)
                val r = (color ushr 16) and 0xff
                val g = (color ushr 8) and 0xff
                val b = color and 0xff
                val maxChannel = max(r, max(g, b))
                val minChannel = min(r, min(g, b))
                val luminance = (r + g + b) / 3
                val neutral = maxChannel - minChannel <= 42 && luminance in 55..225
                val pixelColor = classifyCandlePixel(r, g, b)
                if (neutral) {
                    neutralHits++
                    if (dx == 0) centerIsNeutral = true
                }
                if (pixelColor == expectedColor) {
                    candleColorHits++
                    if (dx == 0) centerMatchesCandle = true
                }
            }
            // A real wick should cross the candle center and remain narrow.
            // A horizontal grid line usually lights up most/all pixels in this scan band.
            val coloredWick = isNarrowCandleWick(centerMatchesCandle, candleColorHits, radius)
            val neutralWick = isNarrowCenteredWick(centerIsNeutral, neutralHits, radius)
            if (!coloredWick && !neutralWick) {
                // Only accept a wick that begins directly at the candle body.
                // Do not skip gaps and accidentally attach a distant grid/axis line.
                break
            }
            run++
            bestRun = max(bestRun, run)
            y += direction
            scanned++
            if (scanned > 1000) break
        }
        return if (bestRun >= 2) bestRun else 0
    }

    private fun median(values: List<Int>): Int {
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private data class Column(
        val x: Int,
        val red: Int,
        val green: Int,
        val minY: Int,
        val maxY: Int
    )

    private data class BodyCandidate(
        val centerX: Int,
        val top: Int,
        val bottom: Int,
        val height: Int,
        val redPixels: Int,
        val greenPixels: Int
    )
}


data class CandleVisualContext(
    val ready: Boolean,
    val direction: String,
    val candleBalance: String,
    val bodyDynamics: String,
    val wickBehavior: String,
    val explanation: String
)

/**
 * Offline screenshot-context diagnostics. Uses only detected pixel geometry;
 * it is deliberately not allowed to emit CALL/PUT or claim verified OHLC.
 */
object CandleVisualContextAnalyzer {
    fun assess(input: List<CandlePixelGeometry>): CandleVisualContext {
        val candles = input.sortedBy { it.centerX }.takeLast(40)
        if (candles.size < 12) {
            return CandleVisualContext(
                false, "НЕ ОПРЕДЕЛЕНО", "недостаточно данных", "не рассчитана",
                "не рассчитано",
                "Для локального визуального контекста нужно минимум 12 распознанных свечей; найдено ${candles.size}"
            )
        }

        val known = candles.count { it.bullishColor == true || it.bearishColor == true }
        if (known < (candles.size * 0.8).toInt()) {
            return CandleVisualContext(
                false, "НЕ ОПРЕДЕЛЕНО", "много неоднозначных цветов", "не рассчитана",
                "не рассчитано",
                "Цвет однозначно распознан менее чем у 80% свечей; направление не оценивается"
            )
        }

        val recent = candles.takeLast(8)
        val bullish = recent.count { it.bullishColor == true }
        val bearish = recent.count { it.bearishColor == true }
        val balance = when {
            bullish >= 6 -> "преобладают бычьи свечи ($bullish/8)"
            bearish >= 6 -> "преобладают медвежьи свечи ($bearish/8)"
            else -> "смешанная последовательность ($bullish зелёных / $bearish красных из 8)"
        }

        // A candle's close edge is the upper body edge for green candles and
        // lower body edge for red candles. Screen Y grows downward.
        val closePoints = recent.mapIndexedNotNull { index, candle ->
            val y = when {
                candle.bullishColor == true -> candle.bodyTopY
                candle.bearishColor == true -> candle.bodyBottomY
                else -> null
            }
            y?.let { index.toDouble() to it.toDouble() }
        }
        val slope = if (closePoints.size >= 6) {
            val meanX = closePoints.map { it.first }.average()
            val meanY = closePoints.map { it.second }.average()
            val denominator = closePoints.sumOf { (x, _) -> (x - meanX) * (x - meanX) }
            if (denominator <= 0.0) 0.0 else
                closePoints.sumOf { (x, y) -> (x - meanX) * (y - meanY) } / denominator
        } else 0.0
        val ySpan = (recent.maxOf { it.bodyBottomY } - recent.minOf { it.bodyTopY }).coerceAtLeast(1)
        val normalizedSlope = slope / ySpan
        val direction = when {
            normalizedSlope < -0.035 && bullish >= 4 -> "ПРЕДВАРИТЕЛЬНО ВВЕРХ"
            normalizedSlope > 0.035 && bearish >= 4 -> "ПРЕДВАРИТЕЛЬНО ВНИЗ"
            else -> "БОКОВОЕ / СМЕШАННОЕ ДВИЖЕНИЕ"
        }

        val earlierBodies = candles.dropLast(5).takeLast(5).map { it.bodyHeightPixels }.sorted()
        val latestBodies = candles.takeLast(5).map { it.bodyHeightPixels }.sorted()
        val earlierMedian = earlierBodies[earlierBodies.size / 2].coerceAtLeast(1)
        val latestMedian = latestBodies[latestBodies.size / 2]
        val bodyDynamics = when {
            latestMedian >= earlierMedian * 1.35 -> "тела увеличиваются: возможное усиление импульса"
            latestMedian <= earlierMedian * 0.70 -> "тела уменьшаются: возможное ослабление импульса"
            else -> "размер тел относительно стабилен"
        }

        val upperLong = recent.count { candle ->
            val wick = candle.upperWickTopY?.let { candle.bodyTopY - it } ?: 0
            wick > candle.bodyHeightPixels
        }
        val lowerLong = recent.count { candle ->
            val wick = candle.lowerWickBottomY?.let { it - candle.bodyBottomY } ?: 0
            wick > candle.bodyHeightPixels
        }
        val wickBehavior = when {
            upperLong >= 3 && upperLong > lowerLong -> "частые длинные верхние тени: возможное отвержение более высоких цен"
            lowerLong >= 3 && lowerLong > upperLong -> "частые длинные нижние тени: возможное отвержение более низких цен"
            else -> "устойчивого перевеса длинных теней не видно"
        }

        val explanation = "Локальный анализатор: ${candles.size} свечей; ${balance}; ${direction.lowercase()}; ${bodyDynamics}; ${wickBehavior}. Это визуальные признаки по пикселям, не подтверждённые рыночные OHLC."
        return CandleVisualContext(true, direction, balance, bodyDynamics, wickBehavior, explanation)
    }
}
