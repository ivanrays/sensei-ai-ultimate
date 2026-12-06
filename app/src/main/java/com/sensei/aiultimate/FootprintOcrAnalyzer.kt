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
    val geometrySummary: String
)

/**
 * OCR geometry diagnostics. It locates text boxes and estimates numeric row/column
 * structure. It deliberately does not infer Bid/Ask values or Delta from OCR alone.
 */
object FootprintOcrAnalyzer {
    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private data class Token(val text: String, val box: Rect) {
        val centerX: Int get() = box.centerX()
        val centerY: Int get() = box.centerY()
        val height: Int get() = max(1, box.height())
    }

    fun analyze(bitmap: Bitmap, callback: (FootprintOcrResult) -> Unit) {
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { result ->
                val allText = result.text
                val normalized = allText.lowercase()
                    .replace("×", "x")
                    .replace("|", " ")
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
                val numeric = tokens.filter { Regex("^[-+]?\\d[\\d,.]*$").matches(it.text) }
                val medianHeight = numeric.map { it.height }.sorted()
                    .let { values -> if (values.isEmpty()) 12 else values[values.size / 2] }
                val rowTolerance = max(8, (medianHeight * 0.8).toInt())
                val columnTolerance = max(18, medianHeight * 2)

                val rows = mutableListOf<MutableList<Token>>()
                numeric.sortedBy { it.centerY }.forEach { token ->
                    val row = rows.lastOrNull()
                    if (row != null && abs(row.map { it.centerY }.average().toInt() - token.centerY) <= rowTolerance) {
                        row.add(token)
                    } else {
                        rows.add(mutableListOf(token))
                    }
                }

                val xCenters = numeric.map { it.centerX }.sorted()
                val columns = mutableListOf<Int>()
                xCenters.forEach { x ->
                    val last = columns.lastOrNull()
                    if (last == null || abs(last - x) > columnTolerance) columns.add(x)
                    else columns[columns.lastIndex] = (last + x) / 2
                }
                val multiColumnRows = rows.count { row ->
                    val centers = row.map { it.centerX }.sorted()
                    centers.zipWithNext().count { (a, b) -> b - a > columnTolerance } >= 1
                }

                val headers = listOfNotNull(
                    if (bid) "Bid" else null,
                    if (ask) "Ask" else null,
                    if (delta) "Delta/CVD" else null,
                    if (volume) "Volume" else null
                )
                val geometry = when {
                    numeric.isEmpty() -> "числовые ячейки не найдены"
                    rows.size < 3 -> "мало числовых строк для проверки таблицы"
                    columns.size < 2 -> "числа распознаны, но отдельные колонки не подтверждены"
                    else -> "строк: ${rows.size}, числовых колонок примерно: ${columns.size}, строк с несколькими ячейками: $multiColumnRows"
                }
                val summary = when {
                    bid && ask && delta -> "Найдены Bid, Ask и Delta/CVD; геометрия ячеек проверяется отдельно"
                    bid && ask -> "Найдены Bid и Ask; Delta пока не подтверждена"
                    headers.isNotEmpty() -> "Найдены подписи: ${headers.joinToString()}; структура колонок не подтверждена"
                    else -> "OCR пока не распознал заголовки Footprint"
                }
                callback(FootprintOcrResult(
                    bid, ask, delta, volume, numeric.size, allText, summary,
                    rows.size, multiColumnRows, columns.size, geometry
                ))
            }
            .addOnFailureListener {
                callback(FootprintOcrResult(
                    false, false, false, false, 0, "",
                    "Ошибка OCR: повторная попытка при следующем кадре",
                    0, 0, 0, "геометрия недоступна"
                ))
            }
    }
}
