package com.example.stockocr

import org.junit.Assert.assertEquals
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
}
