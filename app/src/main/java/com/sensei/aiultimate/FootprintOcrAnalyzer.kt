package com.sensei.aiultimate

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.abs
import kotlin.math.max

data class FootprintOcrResult(
    val bidHeader: Boolean,
    val askHeader: Boolean,
    val deltaHeader: Boolean,
    val volumeHeader: Boolean,
    val numericTokens: Int,
    val recognizedText: String,
    val summary: String,
    val numericRows: Int,
    val multiColumnRows: Int,
    val numericColumns: Int,
    val geometrySummary: String,
    val pairedBarSummaries: List<String>,
    val liveDataPaused: Boolean,
    val priceAxisLabels: Int = 0,
    val priceAxisCalibration: PriceAxisCalibration? = null,
    val priceAxisSummary: String = "ценовая шкала не проверена"
)

object FootprintOcrAnalyzer {
    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private data class Token(val text: String, val box: Rect) {
        val x: Int get() = box.centerX()
        val y: Int get() = box.centerY()
        val h: Int get() = max(1, box.height())
        val number: Long? get() = text.replace(",", "").replace(".", "").toLongOrNull()
    }

    private data class Row(val tokens: MutableList<Token>)
    private data class XColumn(val x: Int, val cells: MutableMap<Int, Token>)

    fun analyze(bitmap: Bitmap, callback: (FootprintOcrResult) -> Unit) {
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                val text = result.text
                val liveDataPaused = Regex("live\\s+data\\s+paused|reconnecting\\s+to\\s+the\\s+server|connection\\s+lost", RegexOption.IGNORE_CASE)
                    .containsMatchIn(text)
                val normalized = text.lowercase().replace("×", "x").replace("|", " ")
                val bid = Regex("\\bbid\\b").containsMatchIn(normalized) ||
                    Regex("\\bb\\s*/?\\s*a\\b").containsMatchIn(normalized)
                val ask = Regex("\\bask\\b").containsMatchIn(normalized)
                val delta = Regex("\\bdelta\\b|\\bcdv\\b|\\bcvd\\b").containsMatchIn(normalized)
                val volume = Regex("\\bvol(?:ume)?\\b").containsMatchIn(normalized)

                val tokens = result.textBlocks.flatMap { block ->
                    block.lines.flatMap { line ->
                        line.elements.mapNotNull { element ->
                            val box = element.boundingBox
                            if (box == null) null else Token(element.text.trim(), Rect(box))
                        }
                    }
                }
                val numeric = tokens.filter {
                    Regex("^[-+]?\\d[\\d,.]*$").matches(it.text) && it.number != null
                }

                // Price-axis OCR is intentionally restricted to the far-right strip.
                // Keep decimal separators for prices; volume-cell parsing above remains separate.
                val axisCandidates = tokens.mapNotNull { token ->
                    val normalizedPrice = token.text.replace(" ", "").replace(",", ".")
                    val isPriceLike = Regex("^[+-]?\\d{1,7}\\.\\d{1,8}$").matches(normalizedPrice)
                    if (isPriceLike && token.x >= bitmap.width * 0.78f) {
                        normalizedPrice.toDoubleOrNull()?.let { PriceAxisLabel(token.y.toFloat(), it) }
                    } else null
                }
                val axisCalibration = PriceAxisCalibrator.calibrate(axisCandidates)
                val axisSummary = when {
                    axisCalibration != null ->
                        "ценовая шкала предварительно откалибрована: меток ${axisCalibration.labelCount}, " +
                            "цена/пиксель ${"%.8f".format(axisCalibration.pricePerPixel)}, " +
                            "макс. ошибка ${"%.6f".format(axisCalibration.maxResidual)}"
                    axisCandidates.size < 3 ->
                        "ценовая шкала: найдено ${axisCandidates.size} подходящих числовых меток справа; нужно минимум 3"
                    else ->
                        "ценовая шкала отклонена: метки не образуют надёжную линейную шкалу"
                }
                val medianHeight = numeric.map { it.h }.sorted()
                    .let { if (it.isEmpty()) 12 else it[it.size / 2] }
                val rowTolerance = max(8, (medianHeight * 0.8).toInt())
                val xTolerance = max(12, (medianHeight * 1.15).toInt())

                val rows = mutableListOf<Row>()
                numeric.sortedBy { it.y }.forEach { token ->
                    val row = rows.lastOrNull()
                    if (row != null && abs(row.tokens.map { it.y }.average().toInt() - token.y) <= rowTolerance) {
                        row.tokens.add(token)
                    } else {
                        rows.add(Row(mutableListOf(token)))
                    }
                }

                val columns = mutableListOf<XColumn>()
                numeric.sortedBy { it.x }.forEach { token ->
                    val rowIndex = rows.indexOfFirst { token in it.tokens }
                    val nearest = columns.minByOrNull { abs(it.x - token.x) }
                    if (nearest != null && abs(nearest.x - token.x) <= xTolerance) {
                        if (rowIndex >= 0) nearest.cells[rowIndex] = token
                    } else {
                        val cells = mutableMapOf<Int, Token>()
                        if (rowIndex >= 0) cells[rowIndex] = token
                        columns.add(XColumn(token.x, cells))
                    }
                }
                val ordered = columns.sortedBy { it.x }
                val gaps = ordered.zipWithNext { a, b -> b.x - a.x }.sorted()
                val medianGap = if (gaps.isEmpty()) 0 else gaps[gaps.size / 2]
                val pairLimit = when {
                    ordered.size == 2 -> Int.MAX_VALUE
                    medianGap > 0 -> (medianGap * 0.72).toInt()
                    else -> 0
                }

                val pairs = mutableListOf<Pair<XColumn, XColumn>>()
                var i = 0
                while (i + 1 < ordered.size) {
                    val left = ordered[i]
                    val right = ordered[i + 1]
                    val gap = right.x - left.x
                    val sharedRows = left.cells.keys.intersect(right.cells.keys)
                    if (gap <= pairLimit && sharedRows.size >= 3) {
                        pairs.add(left to right)
                        i += 2
                    } else {
                        i++
                    }
                }

                var runningCvd = 0L
                // Column geometry alone cannot establish which side is Bid or Ask.
                // Require both explicit headers before assigning direction or deriving Delta/CVD.
                val summaries = if (liveDataPaused || !bid || !ask) emptyList() else pairs.mapNotNull { (left, right) ->
                    val shared = left.cells.keys.intersect(right.cells.keys).sorted()
                    if (shared.size < 3) return@mapNotNull null
                    val bidSum = shared.sumOf { left.cells[it]?.number ?: 0L }
                    val askSum = shared.sumOf { right.cells[it]?.number ?: 0L }
                    val deltaSum = askSum - bidSum
                    runningCvd += deltaSum

                    val rowVolumes = shared.map { row ->
                        row to ((left.cells[row]?.number ?: 0L) + (right.cells[row]?.number ?: 0L))
                    }
                    val poc = rowVolumes.maxByOrNull { it.second }
                    val askImbalances = shared.count { row ->
                        val b = left.cells[row]?.number ?: 0L
                        val a = right.cells[row]?.number ?: 0L
                        a >= 10L && a >= b * 3L
                    }
                    val bidImbalances = shared.count { row ->
                        val b = left.cells[row]?.number ?: 0L
                        val a = right.cells[row]?.number ?: 0L
                        b >= 10L && b >= a * 3L
                    }
                    val stacked = when {
                        askImbalances >= 3 -> "stacked Ask imbalance"
                        bidImbalances >= 3 -> "stacked Bid imbalance"
                        else -> "нет подтверждённого stacked imbalance"
                    }
                    "Bid $bidSum | Ask $askSum | Delta $deltaSum | " +
                        "CVD видимых баров $runningCvd | POC-строка ${poc?.first ?: "-"} | " +
                        "Ask-imb $askImbalances / Bid-imb $bidImbalances | $stacked | строк ${shared.size}"
                }
                val multiRows = rows.count { row ->
                    val xs = row.tokens.map { it.x }.sorted()
                    xs.zipWithNext().count { (a, b) -> b - a > xTolerance } > 0
                }
                val headers = listOfNotNull(
                    if (bid) "Bid" else null,
                    if (ask) "Ask" else null,
                    if (delta) "Delta/CVD" else null,
                    if (volume) "Volume" else null
                )
                val geometry = when {
                    numeric.isEmpty() -> "числовые ячейки не найдены"
                    rows.size < 3 -> "мало числовых строк"
                    summaries.isNotEmpty() -> "строк ${rows.size}, колонок ${ordered.size}; ${summaries.joinToString(" || ")}"
                    !bid || !ask -> "строк ${rows.size}, колонок ${ordered.size}; Delta/CVD заблокированы: не распознаны оба заголовка Bid и Ask"
                    else -> "строк ${rows.size}, колонок ${ordered.size}; пары Bid/Ask не подтверждены"
                }
                val summary = when {
                    bid && ask -> "Найдены подписи Bid/Ask; проверена геометрия числовых колонок"
                    headers.isNotEmpty() -> "Найдены подписи: ${headers.joinToString()}; пара колонок не подтверждена"
                    else -> "OCR пока не распознал заголовки Footprint"
                }
                callback(FootprintOcrResult(
                    bid, ask, delta, volume, numeric.size, text,
                    if (liveDataPaused) "Данные графика приостановлены или идёт переподключение — расчёты заблокированы" else summary,
                    rows.size, multiRows, ordered.size,
                    if (liveDataPaused) "LIVE DATA PAUSED: обнови соединение источника" else geometry,
                    summaries, liveDataPaused,
                    axisCandidates.size, axisCalibration, axisSummary
                ))
            }
            .addOnFailureListener {
                callback(FootprintOcrResult(
                    false, false, false, false, 0, "",
                    "Ошибка OCR: повторная попытка при следующем кадре",
                    0, 0, 0, "геометрия недоступна", emptyList(), false,
                    0, null, "ценовая шкала недоступна из-за ошибки OCR"
                ))
            }
            .addOnCanceledListener {
                callback(FootprintOcrResult(
                    false, false, false, false, 0, "",
                    "OCR отменён: повторная попытка при следующем кадре",
                    0, 0, 0, "геометрия недоступна", emptyList(), false,
                    0, null, "ценовая шкала недоступна из-за отмены OCR"
                ))
            }
    }
}
