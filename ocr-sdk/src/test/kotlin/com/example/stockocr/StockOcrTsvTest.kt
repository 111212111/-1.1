package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StockOcrTsvTest {
    @Test
    fun exportsExactlyThirtySixColumnsAndOneRowPerResult() {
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
