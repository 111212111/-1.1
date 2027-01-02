package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StockOcrTsvTest {
    @Test
    fun exportsExactlyThirtySixColumnsAndOneRowPerStock() {
        val result = StockOcrResult(
            id = "sample",
            sourceApp = StockApp.EAST_MONEY,
            imageWidth = 1080,
            imageHeight = 2400,
            fields = StockFields(stockCode = "600665", stockName = "天地源"),
            detections = emptyList(),
            auctionChart = null,
            warnings = emptyList(),
            confidence = 0.9f,
            usedFallbackModel = false,
            elapsedMs = 100
        )
        val lines = StockOcrTsv.encode(StockOcrBatchResult(listOf(result))).lines()
        assertEquals(2, lines.size)
        assertEquals(36, lines[0].split('\t').size)
        assertEquals(36, lines[1].split('\t').size)
        assertEquals("股票", lines[0].split('\t')[1])
        assertEquals("天地源", lines[1].split('\t')[1])
        assertEquals("600665", lines[1].split('\t')[2])
        assertTrue(lines[1].split('\t')[3].isEmpty())
    }

    @Test
    fun mergesFourScreenshotsIntoOneStockRowAndSeparatesMorningFromClose() {
        fun result(id: String, phase: StockImagePhase, change: String) = StockOcrResult(
            id = id,
            sourceApp = if (phase == StockImagePhase.MORNING) StockApp.EAST_MONEY else StockApp.TONG_HUASHUN,
            imageWidth = 1080,
            imageHeight = 2400,
            fields = StockFields(stockCode = "002017", stockName = "东信和平", changePercent = change),
            detections = emptyList(),
            auctionChart = null,
            warnings = emptyList(),
            confidence = 0.9f,
            usedFallbackModel = false,
            elapsedMs = 100,
            phase = phase
        )
        val batch = StockOcrBatchResult(listOf(
            result("morning-1", StockImagePhase.MORNING, "7.87%"),
            result("morning-2", StockImagePhase.MORNING, "7.87%"),
            result("close-1", StockImagePhase.CLOSE, "3.21%"),
            result("close-2", StockImagePhase.CLOSE, "3.21%")
        ))
        val lines = batch.toTsv().lines()
        assertEquals(2, lines.size)
        val row = lines[1].split('\t')
        assertEquals("东信和平", row[1])
        assertEquals("002017", row[2])
        assertEquals("7.87%", row[11])
        assertEquals("3.21%", row[27])
        assertEquals(2, batch.stockRecords.single().morningImageIds.size)
        assertEquals(2, batch.stockRecords.single().closeImageIds.size)
    }

    @Test
    fun mapsRecognizedMorningAndCloseFieldsToTheirCatalogColumns() {
        fun result(
            id: String,
            phase: StockImagePhase,
            fields: StockFields
        ) = StockOcrResult(
            id = id,
            sourceApp = if (phase == StockImagePhase.MORNING) StockApp.EAST_MONEY else StockApp.TONG_HUASHUN,
            imageWidth = 1080,
            imageHeight = 2400,
            fields = fields,
            detections = emptyList(),
            auctionChart = null,
            warnings = if (id == "close-2") listOf("封板基因字段需人工复核") else emptyList(),
            confidence = 0.9f,
            usedFallbackModel = false,
            elapsedMs = 100,
            phase = phase
        )

        val batch = StockOcrBatchResult(listOf(
            result(
                "morning-1",
                StockImagePhase.MORNING,
                StockFields(
                    stockCode = "600000",
                    stockName = "浦发银行",
                    changePercent = "+4.08%",
                    volumeRatio = "1.35",
                    auctionAmountWan = "1250",
                    auctionTurnoverRate = "2.6%",
                    floatMarketCapYi = "38.5"
                )
            ),
            result("morning-2", StockImagePhase.MORNING, StockFields(stockCode = "600000", stockName = "浦发银行")),
            result(
                "close-1",
                StockImagePhase.CLOSE,
                StockFields(
                    stockCode = "600000",
                    stockName = "浦发银行",
                    changePercent = "+3.21%",
                    limitUpSealSuccessRate = "87.5%",
                    limitUpCountOneYear = "9",
                    nextDayOpenChangePercent = "3.33%",
                    nextDayCloseChangePercent = "2.13%"
                )
            ),
            result(
                "close-2",
                StockImagePhase.CLOSE,
                StockFields(stockCode = "600000", stockName = "浦发银行")
            )
        ))

        val row = batch.toTsv().lines()[1].split('\t')
        assertEquals("浦发银行", row[1])
        assertEquals("600000", row[2])
        assertEquals("+4.08%", row[11])
        assertEquals("1.35", row[12])
        assertEquals("1250", row[13])
        assertEquals("2.6%", row[14])
        assertEquals("3.51", row[15])
        assertEquals("38.5", row[16])
        assertEquals("+3.21%", row[27])
        assertEquals("87.5%", row[31])
        assertEquals("9", row[32])
        assertEquals("3.33%", row[33])
        assertEquals("2.13%", row[34])
        assertTrue(row[5].isEmpty()) // Rule-engine-owned field remains blank.
        assertTrue(row[35].contains("封板基因字段需人工复核"))
    }

    @Test
    fun mapsExplicitDateAndBoardFieldsToFirstFiveColumns() {
        val result = StockOcrResult(
            id = "board",
            sourceApp = StockApp.EAST_MONEY,
            imageWidth = 500,
            imageHeight = 300,
            fields = StockFields(
                stockName = "测试股票",
                stockCode = "600000",
                tradeDate = "2027-01-02",
                isFirstBoard = "是",
                boardHeight = "1"
            ),
            detections = emptyList(),
            auctionChart = null,
            warnings = emptyList(),
            confidence = 0.95f,
            usedFallbackModel = false,
            elapsedMs = 10
        )
        val row = StockOcrTsv.encode(StockOcrBatchResult(listOf(result))).lines()[1].split('\t')
        assertEquals("2027-01-02", row[0])
        assertEquals("测试股票", row[1])
        assertEquals("600000", row[2])
        assertEquals("是", row[3])
        assertEquals("1", row[4])
    }

    @Test
    fun exportsHeaderlessRowsAndSanitizesCellSeparators() {
        val result = StockOcrResult(
            id = "sample",
            sourceApp = StockApp.AUTO,
            imageWidth = 1,
            imageHeight = 1,
            fields = StockFields(stockName = "甲\t乙\n丙"),
            detections = emptyList(),
            auctionChart = null,
            warnings = emptyList(),
            confidence = 0f,
            usedFallbackModel = false,
            elapsedMs = 0
        )
        val output = StockOcrTsv.encode(StockOcrBatchResult(listOf(result)), includeHeader = false)
        assertEquals(36, output.split('\t').size)
        assertEquals("甲 乙 丙", output.split('\t')[1])
    }
    
    @Test
    fun morningOnlyBatchDoesNotWarnAboutMissingClosingScreenshots() {
        fun result(id: String) = StockOcrResult(
            id = id,
            sourceApp = StockApp.EAST_MONEY,
            imageWidth = 1080,
            imageHeight = 2400,
            fields = StockFields(stockCode = "600000", stockName = "浦发银行"),
            detections = emptyList(),
            auctionChart = null,
            warnings = emptyList(),
            confidence = 0.9f,
            usedFallbackModel = false,
            elapsedMs = 100,
            phase = StockImagePhase.MORNING
        )
        val record = StockOcrBatchResult(listOf(result("morning-1"), result("morning-2"))).stockRecords.single()
        assertEquals(2, record.morningImageIds.size)
        assertTrue(record.closeImageIds.isEmpty())
        assertFalse(record.warnings.any { it.contains("收盘同花顺截图数量") })
    }

    @Test
    fun closingOnlyBatchDoesNotWarnAboutMissingMorningScreenshots() {
        fun result(id: String) = StockOcrResult(
            id = id,
            sourceApp = StockApp.TONG_HUASHUN,
            imageWidth = 1080,
            imageHeight = 2400,
            fields = StockFields(stockCode = "600000", stockName = "浦发银行"),
            detections = emptyList(),
            auctionChart = null,
            warnings = emptyList(),
            confidence = 0.9f,
            usedFallbackModel = false,
            elapsedMs = 100,
            phase = StockImagePhase.CLOSE
        )
        val record = StockOcrBatchResult(listOf(result("close-1"), result("close-2"))).stockRecords.single()
        assertEquals(2, record.closeImageIds.size)
        assertTrue(record.morningImageIds.isEmpty())
        assertFalse(record.warnings.any { it.contains("早盘东方财富截图数量") })
    }

    @Test
    fun mixedBatchStillWarnsWhenAnIncludedPhaseHasOnlyOneScreenshot() {
        fun result(id: String, phase: StockImagePhase) = StockOcrResult(
            id = id,
            sourceApp = if (phase == StockImagePhase.MORNING) StockApp.EAST_MONEY else StockApp.TONG_HUASHUN,
            imageWidth = 1080,
            imageHeight = 2400,
            fields = StockFields(stockCode = "600000", stockName = "浦发银行"),
            detections = emptyList(),
            auctionChart = null,
            warnings = emptyList(),
            confidence = 0.9f,
            usedFallbackModel = false,
            elapsedMs = 100,
            phase = phase
        )
        val record = StockOcrBatchResult(listOf(
            result("morning-1", StockImagePhase.MORNING),
            result("morning-2", StockImagePhase.MORNING),
            result("close-1", StockImagePhase.CLOSE)
        )).stockRecords.single()
        assertFalse(record.warnings.any { it.contains("早盘东方财富截图数量") })
        assertTrue(record.warnings.any { it.contains("收盘同花顺截图数量为 1 张") })
    }

    @Test
    fun derivesBidAskAmountsRatioAndDifferenceFromFirstLevelOnly() {
        val fields = StockFields(
            bidPrices = listOf("10.48", "10.47"),
            askPrices = listOf("10.52", "10.53"),
            bidVolumesHands = listOf("751", "900"),
            askVolumesHands = listOf("30", "50")
        )
        val metrics = StockDerivedFields.orderBook(fields)
        assertEquals("78.7048", metrics.bestBidAmountWan)
        assertEquals("3.156", metrics.bestAskAmountWan)
        assertEquals("24.93814956", metrics.bidAskRatio)
        assertEquals("75.5488", metrics.bidAskAmountDifferenceWan)
    }

    @Test
    fun leavesRatioAndDifferenceEmptyWhenEitherFirstLevelIsMissing() {
        val metrics = StockDerivedFields.orderBook(
            StockFields(bidPrices = listOf("10.48"), bidVolumesHands = listOf("751"))
        )
        assertEquals("78.7048", metrics.bestBidAmountWan)
        assertEquals(null, metrics.bestAskAmountWan)
        assertEquals(null, metrics.bidAskRatio)
        assertEquals(null, metrics.bidAskAmountDifferenceWan)
    }

    @Test
    fun mapsDerivedOrderBookValuesIntoTheCorrectTsvColumns() {
        val result = StockOcrResult(
            id = "order-book",
            sourceApp = StockApp.EAST_MONEY,
            imageWidth = 500,
            imageHeight = 300,
            fields = StockFields(
                stockCode = "600000",
                stockName = "浦发银行",
                bidPrices = listOf("10.48"),
                askPrices = listOf("10.52"),
                bidVolumesHands = listOf("751"),
                askVolumesHands = listOf("30")
            ),
            detections = emptyList(),
            auctionChart = null,
            warnings = emptyList(),
            confidence = 0.95f,
            usedFallbackModel = false,
            elapsedMs = 10
        )
        val row = StockOcrTsv.encode(StockOcrBatchResult(listOf(result))).lines()[1].split('\t')
        assertEquals("78.7048", row[17])
        assertEquals("3.156", row[18])
        assertEquals("24.93814956", row[19])
        assertEquals("75.5488", row[22])
    }

}
