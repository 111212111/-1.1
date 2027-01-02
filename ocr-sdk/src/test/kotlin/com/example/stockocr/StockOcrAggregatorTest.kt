package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StockOcrAggregatorTest {
    @Test
    fun suppressesResolvedMissingFieldWarningsAtStockLevel() {
        val codeAndPercent = result(
            id = "header",
            fields = StockFields(stockCode = "000721", stockName = "西安饮食", changePercent = "5.77%")
        )
        val partial = result(
            id = "quote",
            fields = StockFields(stockName = "西安饮食"),
            warnings = listOf("未识别到有效的 6 位 A 股代码", "未识别到涨跌幅")
        )

        val record = StockOcrAggregator.aggregate(listOf(codeAndPercent, partial)).single()

        assertEquals("000721", record.stockCode)
        assertEquals("5.77%", record.auctionChangePercent)
        assertFalse(record.warnings.contains("未识别到有效的 6 位 A 股代码"))
        assertFalse(record.warnings.contains("未识别到涨跌幅"))
        // Per-image diagnostics remain intact for troubleshooting.
        assertEquals(listOf("未识别到有效的 6 位 A 股代码", "未识别到涨跌幅"), partial.warnings)
    }

    @Test
    fun mixedPhaseBatchDoesNotWarnForPhasesAbsentFromThatStock() {
        val morningStock = listOf(
            result("morning-a-1", StockFields(stockCode = "000001", stockName = "平安银行"), phase = StockImagePhase.MORNING),
            result("morning-a-2", StockFields(stockCode = "000001", stockName = "平安银行"), phase = StockImagePhase.MORNING)
        )
        val closingStock = listOf(
            result("close-b-1", StockFields(stockCode = "000002", stockName = "万科A"), phase = StockImagePhase.CLOSE),
            result("close-b-2", StockFields(stockCode = "000002", stockName = "万科A"), phase = StockImagePhase.CLOSE)
        )

        val records = StockOcrAggregator.aggregate(morningStock + closingStock)
        val morning = records.single { it.stockCode == "000001" }
        val closing = records.single { it.stockCode == "000002" }

        assertTrue(morning.warnings.none { it.startsWith("收盘同花顺截图数量") })
        assertTrue(closing.warnings.none { it.startsWith("早盘东方财富截图数量") })
    }

    @Test
    fun incompletePhaseStillWarnsWhenThatStockHasSomeImagesInThePhase() {
        val partialMorningStock = result(
            "morning-a",
            StockFields(stockCode = "000001", stockName = "平安银行"),
            phase = StockImagePhase.MORNING
        )
        val completeClosingStock = listOf(
            result("close-b-1", StockFields(stockCode = "000002", stockName = "万科A"), phase = StockImagePhase.CLOSE),
            result("close-b-2", StockFields(stockCode = "000002", stockName = "万科A"), phase = StockImagePhase.CLOSE)
        )

        val records = StockOcrAggregator.aggregate(listOf(partialMorningStock) + completeClosingStock)
        val morning = records.single { it.stockCode == "000001" }

        assertTrue(morning.warnings.any { it == "早盘东方财富截图数量为 1 张，预期 2 张" })
        assertTrue(morning.warnings.none { it.startsWith("收盘同花顺截图数量") })
    }

    private fun result(
        id: String,
        fields: StockFields,
        warnings: List<String> = emptyList(),
        phase: StockImagePhase = StockImagePhase.MORNING
    ) = StockOcrResult(
        id = id,
        sourceApp = if (phase == StockImagePhase.MORNING) StockApp.EAST_MONEY else StockApp.TONG_HUASHUN,
        imageWidth = 1080,
        imageHeight = 2400,
        fields = fields,
        detections = emptyList(),
        auctionChart = null,
        warnings = warnings,
        confidence = if (fields.stockCode != null) 0.95f else 0.8f,
        usedFallbackModel = false,
        elapsedMs = 10,
        phase = phase
    )
}
