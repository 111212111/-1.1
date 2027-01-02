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

    @Test
    fun phaseSpecificFieldsNeverBorrowValuesFromTheOtherPhase() {
        val closingOnly = result(
            id = "close-only",
            fields = StockFields(
                stockCode = "000001",
                stockName = "平安银行",
                volumeRatio = "9.9",
                auctionAmountWan = "888",
                auctionTurnoverRate = "8.8%",
                floatMarketCapYi = "999",
                bidPrices = listOf("99.99"),
                askPrices = listOf("99.98"),
                bidVolumesHands = listOf("9999"),
                askVolumesHands = listOf("8888"),
                limitUpSealSuccessRate = "70%",
                limitUpCountOneYear = "12"
            ),
            phase = StockImagePhase.CLOSE
        )
        val morningOnly = result(
            id = "morning-only",
            fields = StockFields(
                stockCode = "000002",
                stockName = "万科A",
                volumeRatio = "1.2",
                auctionAmountWan = "120",
                auctionTurnoverRate = "1.5%",
                floatMarketCapYi = "80"
            ),
            phase = StockImagePhase.MORNING
        )

        val closingRecord = StockOcrAggregator.aggregate(listOf(closingOnly)).single()
        assertEquals(null, closingRecord.fields.volumeRatio)
        assertEquals(null, closingRecord.fields.auctionAmountWan)
        assertEquals(null, closingRecord.fields.auctionTurnoverRate)
        assertEquals(null, closingRecord.fields.floatMarketCapYi)
        assertTrue(closingRecord.fields.bidPrices.isEmpty())
        assertEquals("70%", closingRecord.fields.limitUpSealSuccessRate)
        assertEquals("12", closingRecord.fields.limitUpCountOneYear)

        val morningRecord = StockOcrAggregator.aggregate(listOf(morningOnly)).single()
        assertEquals("1.2", morningRecord.fields.volumeRatio)
        assertEquals(null, morningRecord.fields.limitUpSealSuccessRate)
        assertEquals(null, morningRecord.fields.limitUpCountOneYear)
    }

    @Test
    fun missingMorningOrderBookDoesNotFallBackToClosingScreenshot() {
        val morning = result(
            id = "morning",
            fields = StockFields(stockCode = "000001", stockName = "平安银行"),
            phase = StockImagePhase.MORNING
        )
        val close = result(
            id = "close",
            fields = StockFields(
                stockCode = "000001",
                stockName = "平安银行",
                bidPrices = listOf("99.99"),
                askPrices = listOf("99.98"),
                bidVolumesHands = listOf("9999"),
                askVolumesHands = listOf("8888")
            ),
            phase = StockImagePhase.CLOSE
        )
        val record = StockOcrAggregator.aggregate(listOf(morning, close)).single()
        val metrics = StockDerivedFields.orderBook(record.fields)
        assertEquals(null, metrics.bestBidAmountWan)
        assertEquals(null, metrics.bestAskAmountWan)
        assertEquals(null, metrics.bidAskRatio)
        assertEquals(null, metrics.bidAskAmountDifferenceWan)
    }

    @Test
    fun orderBookMetricsAlwaysComeFromMorningScreenshotPhase() {
        val morning = result(
            id = "morning",
            fields = StockFields(
                stockCode = "000001",
                stockName = "平安银行",
                bidPrices = listOf("10.48"),
                askPrices = listOf("10.52"),
                bidVolumesHands = listOf("751"),
                askVolumesHands = listOf("30")
            ),
            phase = StockImagePhase.MORNING
        )
        val close = result(
            id = "close",
            fields = StockFields(
                stockCode = "000001",
                stockName = "平安银行",
                bidPrices = listOf("99.99"),
                askPrices = listOf("99.98"),
                bidVolumesHands = listOf("9999"),
                askVolumesHands = listOf("8888")
            ),
            phase = StockImagePhase.CLOSE
        )
        val record = StockOcrAggregator.aggregate(listOf(morning, close)).single()
        val metrics = StockDerivedFields.orderBook(record.fields)
        assertEquals("78.7048", metrics.bestBidAmountWan)
        assertEquals("3.156", metrics.bestAskAmountWan)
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
