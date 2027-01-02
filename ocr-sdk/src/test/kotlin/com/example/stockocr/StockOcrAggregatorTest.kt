package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun result(
        id: String,
        fields: StockFields,
        warnings: List<String> = emptyList()
    ) = StockOcrResult(
        id = id,
        sourceApp = StockApp.EAST_MONEY,
        imageWidth = 1080,
        imageHeight = 2400,
        fields = fields,
        detections = emptyList(),
        auctionChart = null,
        warnings = warnings,
        confidence = if (fields.stockCode != null) 0.95f else 0.8f,
        usedFallbackModel = false,
        elapsedMs = 10,
        phase = StockImagePhase.MORNING
    )
}
