package com.sensei.aiultimate

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

data class FootprintOcrResult(
    val bidHeader: Boolean,
    val askHeader: Boolean,
    val deltaHeader: Boolean,
    val volumeHeader: Boolean,
    val numericTokens: Int,
    val recognizedText: String,
    val summary: String
)

/**
 * On-device OCR for visible footprint labels and numeric cells.
 * OCR output is evidence only: column geometry and row pairing still need
 * validation before calculating real Bid x Ask delta or CVD.
 */
object FootprintOcrAnalyzer {
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    fun analyze(bitmap: Bitmap, callback: (FootprintOcrResult) -> Unit) {
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { result ->
                val text = result.text
                val normalized = text.lowercase()
                    .replace("×", "x")
                    .replace("|", " ")
                val bid = Regex("\\bbid\\b").containsMatchIn(normalized) ||
                    Regex("\\bb\\s*/?\\s*a\\b").containsMatchIn(normalized)
                val ask = Regex("\\bask\\b").containsMatchIn(normalized)
                val delta = Regex("\\bdelta\\b|\\bcdv\\b|\\bcvd\\b").containsMatchIn(normalized)
                val volume = Regex("\\bvol(?:ume)?\\b").containsMatchIn(normalized)
                val numbers = Regex("[-+]?\\d[\\d.,]*").findAll(text).count()
                val headers = listOfNotNull(
                    if (bid) "Bid" else null,
                    if (ask) "Ask" else null,
                    if (delta) "Delta/CVD" else null,
                    if (volume) "Volume" else null
                )
                val summary = when {
                    bid && ask && delta -> "OCR нашёл Bid, Ask и Delta/CVD; требуется проверка привязки чисел к колонкам"
                    bid && ask -> "OCR нашёл Bid и Ask; Delta пока не подтверждена"
                    headers.isNotEmpty() -> "Найдены подписи: ${headers.joinToString()}; структура колонок не подтверждена"
                    else -> "OCR пока не распознал заголовки Footprint"
                }
                callback(FootprintOcrResult(bid, ask, delta, volume, numbers, text, summary))
            }
            .addOnFailureListener {
                callback(FootprintOcrResult(false, false, false, false, 0, "", "Ошибка OCR: повторная попытка при следующем кадре"))
            }
    }
}
