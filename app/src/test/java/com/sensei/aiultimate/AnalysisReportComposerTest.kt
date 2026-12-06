package com.sensei.aiultimate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisReportComposerTest {
    @Test
    fun screenshotDiagnosticsAlwaysRemainNoTradeUntilOhlcIsVerified() {
        val report = AnalysisReportComposer.compose(
            candleDetection = "15 свечей",
            visualContext = "длинные верхние тени",
            candlePatterns = "возможный doji",
            visualLevels = "поддержка в пикселях",
            footprintDiagnostics = "Bid/Ask не подтверждены",
            priceAxisCalibrated = true,
            mappedCandidateCount = 18,
            sequenceAccepted = true,
            structureSummary = "предварительная восходящая структура"
        )

        assertEquals(TradeDecision.NO_TRADE, report.decision)
        assertTrue(report.render().contains("SENSEI — ЕДИНЫЙ ОТЧЁТ"))
        assertTrue(report.render().contains("OHLC не подтверждены"))
        assertTrue(report.render().contains("CALL/PUT заблокированы"))
    }

    @Test
    fun failedPriceCalibrationIsExplicitlyLowQuality() {
        val report = AnalysisReportComposer.compose(
            candleDetection = "цвета найдены",
            visualContext = "неясно",
            candlePatterns = "нет",
            visualLevels = "нет",
            footprintDiagnostics = "нет",
            priceAxisCalibrated = false,
            mappedCandidateCount = 0,
            sequenceAccepted = false,
            structureSummary = "не определена"
        )

        assertTrue(report.dataQuality.startsWith("НИЗКОЕ"))
        assertEquals(TradeDecision.NO_TRADE, report.decision)
    }
}
