package com.sensei.aiultimate

data class AnalysisReport(
    val decision: TradeDecision,
    val dataQuality: String,
    val sections: List<Pair<String, String>>,
    val disclaimer: String
) {
    fun render(): String = buildString {
        appendLine("SENSEI — ЕДИНЫЙ ОТЧЁТ")
        appendLine("РЕШЕНИЕ: ${decision.name}")
        appendLine("КАЧЕСТВО ДАННЫХ: $dataQuality")
        sections.forEach { (title, body) ->
            appendLine()
            appendLine("$title: $body")
        }
        appendLine()
        append(disclaimer)
    }
}

/**
 * Combines screen-derived diagnostics into one readable report.
 * Pixel/OCR-derived candidates are not verified exchange OHLC; therefore
 * this composer intentionally cannot emit CALL or PUT.
 */
object AnalysisReportComposer {
    fun compose(
        candleDetection: String,
        visualContext: String,
        candlePatterns: String,
        visualLevels: String,
        footprintDiagnostics: String,
        priceAxisCalibrated: Boolean,
        mappedCandidateCount: Int,
        sequenceAccepted: Boolean,
        structureSummary: String
    ): AnalysisReport {
        val quality = when {
            !priceAxisCalibrated -> "НИЗКОЕ — ценовая шкала не откалибрована"
            mappedCandidateCount < 12 -> "НИЗКОЕ — найдено менее 12 кандидатов свечей"
            !sequenceAccepted -> "ОГРАНИЧЕННОЕ — последовательность не прошла проверку"
            else -> "ПРЕДВАРИТЕЛЬНОЕ — структура распознана по экранным пикселям, OHLC не подтверждены"
        }
        return AnalysisReport(
            decision = TradeDecision.NO_TRADE,
            dataQuality = quality,
            sections = listOf(
                "РАСПОЗНАВАНИЕ СВЕЧЕЙ" to candleDetection,
                "КОНТЕКСТ И ТЕНИ" to visualContext,
                "СВЕЧНЫЕ МОДЕЛИ" to candlePatterns,
                "ВИЗУАЛЬНЫЕ УРОВНИ" to visualLevels,
                "СТРУКТУРА РЫНКА" to structureSummary,
                "ДОПОЛНИТЕЛЬНАЯ ДИАГНОСТИКА" to footprintDiagnostics
            ),
            disclaimer = "CALL/PUT заблокированы: экранные оценки не являются проверенными рыночными OHLC. " +
                "Это диагностический отчёт, не вероятность выигрыша и не гарантия результата."
        )
    }
}
