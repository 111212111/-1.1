package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Test

class StockFieldExtractorTest {
    private val extractor = StockFieldExtractor()

    @Test
    fun extractsAndNormalizesQuoteFields() {
        val items = listOf(
            detection("600000", 20, 20),
            detection("浦发银行", 20, 55),
            detection("现价", 300, 100),
            detection("10.50", 390, 100),
            detection("涨跌幅", 300, 130),
            detection("+1.25%", 390, 130),
            detection("09:25", 20, 180)
        )

        val (fields, warnings) = extractor.extract(items, 500, 300)

        assertEquals("600000", fields.stockCode)
        assertEquals("浦发银行", fields.stockName)
        assertEquals("10.5", fields.lastPrice)
        assertEquals("1.25%", fields.changePercent)
        assertEquals("09:25", fields.auctionTime)
        assertEquals(false, warnings.contains("未识别到有效的 6 位 A 股代码"))
    }

    @Test
    fun doesNotInventFieldsWhenTextIsMissing() {
        val (fields, warnings) = extractor.extract(listOf(detection("自选股", 10, 10)), 300, 200)

        assertEquals(null, fields.stockCode)
        assertEquals(null, fields.lastPrice)
        assertEquals(true, warnings.isNotEmpty())
    }

    @Test
    fun expandsQuantityUnitsAndReadsOrderBookPrices() {
        val items = listOf(
            detection("成交量", 300, 100),
            detection("2.5万手", 390, 100),
            detection("买一", 300, 150),
            detection("10.48", 390, 150),
            detection("卖一", 300, 180),
            detection("10.52", 390, 180)
        )

        val (fields, _) = extractor.extract(items, 500, 300)

        assertEquals("2500000", fields.volume)
        assertEquals(listOf("10.48"), fields.bidPrices)
        assertEquals(listOf("10.52"), fields.askPrices)
    }

    private fun detection(text: String, x: Int, y: Int) =
        TextDetection(text, 0.95f, x, y, x + 70, y + 20)
}
