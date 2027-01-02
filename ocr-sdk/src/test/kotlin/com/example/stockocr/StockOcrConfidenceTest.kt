package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StockOcrConfidenceTest {
    private val scorer = StockOcrConfidence()

    @Test
    fun unrelatedNavigationAndChartAxisDetectionsDoNotChangeFieldConfidence() {
        val fields = StockFields(
            stockCode = "000001",
            lastPrice = "10.5",
            changePercent = "1.2%"
        )
        val relevant = listOf(
            detection("000001", 30, 20, 0.96f),
            detection("平安银行", 110, 20, 0.95f),
            detection("现价", 500, 300, 0.90f),
            detection("10.5", 580, 300, 0.92f),
            detection("涨跌幅", 500, 340, 0.91f),
            detection("1.2%", 590, 340, 0.93f),
            detection("行情 自选 交易", 20, 20, 0.05f)
        )
        val noisy = relevant + listOf(
            detection("自选 行情 交易 资讯", 20, 1800, 0.05f),
            detection("09:15 09:20 09:25", 100, 900, 0.10f),
            detection("分时 五日 日K", 20, 1200, 0.08f)
        )

        val cleanScore = scorer.score(relevant, fields, 1080, 2400)
        val noisyScore = scorer.score(noisy, fields, 1080, 2400)

        assertEquals(cleanScore, noisyScore, 0.0001f)
    }

    @Test
    fun lowConfidenceFieldEvidenceLowersScoreEvenWhenUnrelatedTextIsExcellent() {
        val fields = StockFields(
            stockCode = "000001",
            lastPrice = "10.5",
            changePercent = "1.2%"
        )
        val lowEvidence = listOf(
            detection("000001", 30, 20, 0.45f),
            detection("平安银行", 110, 20, 0.45f),
            detection("现价", 500, 300, 0.40f),
            detection("10.5", 580, 300, 0.42f),
            detection("涨跌幅", 500, 340, 0.40f),
            detection("1.2%", 590, 340, 0.42f),
            detection("行情 自选 交易", 20, 20, 1f)
        )
        val unrelatedHighConfidence = lowEvidence + listOf(
            detection("自选股 行情 交易", 20, 1800, 1f),
            detection("09:15 09:20 09:25", 100, 900, 1f)
        )

        val baseline = scorer.score(lowEvidence, fields, 1080, 2400)
        val withNoise = scorer.score(unrelatedHighConfidence, fields, 1080, 2400)

        assertEquals(baseline, withNoise, 0.0001f)
        assertTrue(withNoise < 0.75f)
    }

    @Test
    fun emptyEvidenceHasZeroConfidence() {
        assertEquals(0f, scorer.score(emptyList(), StockFields(), 1080, 2400), 0f)
    }

    private fun detection(text: String, x: Int, y: Int, confidence: Float) =
        TextDetection(text, confidence, x, y, x + 70, y + 20)
}
