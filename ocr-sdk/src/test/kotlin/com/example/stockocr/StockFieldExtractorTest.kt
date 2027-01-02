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
    fun extractsStockCodeSplitAcrossAdjacentOcrBoxes() {
        val items = listOf(
            detection("西安饮食", 20, 20),
            detection("000", 160, 20),
            detection("721", 195, 20)
        )
        val (fields, warnings) = extractor.extract(items, 500, 300)
        assertEquals("000721", fields.stockCode)
        assertEquals(false, warnings.contains("未识别到有效的 6 位 A 股代码"))
    }

    @Test
    fun rejectsUnsupportedSixDigitPrefixes() {
        val (fields, warnings) = extractor.extract(
            listOf(detection("500000", 20, 20)), 500, 300
        )
        assertEquals(null, fields.stockCode)
        assertEquals(true, warnings.contains("未识别到有效的 6 位 A 股代码"))
    }

    @Test
    fun recoversPercentWhenOcrOmitsPercentGlyph() {
        val items = listOf(
            detection("涨跌幅", 20, 100),
            detection("5.79", 100, 100)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals("5.79%", fields.changePercent)
    }

    @Test
    fun recoversPercentWhenLabelAndValueBoxesHaveSlightlyDifferentBaselines() {
        val items = listOf(
            detection("涨跌幅", 20, 100),
            detection("5.79%", 100, 114)
        )
        val (fields, warnings) = extractor.extract(items, 500, 300)
        assertEquals("5.79%", fields.changePercent)
        assertEquals(false, warnings.contains("未识别到涨跌幅"))
    }

    @Test
    fun doesNotBorrowPercentAcrossAnInterveningFieldLabel() {
        val items = listOf(
            detection("涨跌幅", 20, 100),
            detection("换手率", 100, 100),
            detection("2.60%", 180, 114)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals(null, fields.changePercent)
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
            detection("成交量", 300, 100), detection("2.5万手", 390, 100),
            detection("买一", 300, 150), detection("10.48", 390, 150),
            detection("卖一", 300, 180), detection("10.52", 390, 180)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals("2500000", fields.volume)
        assertEquals(listOf("10.48"), fields.bidPrices)
        assertEquals(listOf("10.52"), fields.askPrices)
    }

    @Test
    fun expandsThousandsSeparatorsBeforeApplyingShareUnits() {
        val items = listOf(
            detection("成交量", 300, 100),
            detection("1,234手", 390, 100)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals("123400", fields.volume)
    }

    @Test
    fun expandsThousandsSeparatorsWithTenThousandShareUnits() {
        val items = listOf(
            detection("成交量", 300, 100),
            detection("1,234万手", 390, 100)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals("1234000000", fields.volume)
    }

    @Test
    fun doesNotTreatNumericOrderBookLabelsAsPrices() {
        val items = listOf(
            detection("买1", 300, 100), detection("10.48", 380, 100),
            detection("卖1", 300, 130), detection("10.52", 380, 130)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals(listOf("10.48"), fields.bidPrices)
        assertEquals(listOf("10.52"), fields.askPrices)
    }

    @Test
    fun extractsPriceWhenOrderBookLabelAndPriceShareOneOcrBox() {
        val items = listOf(
            detection("买1 10.48", 300, 100),
            detection("卖1 10.52", 300, 130)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals(listOf("10.48"), fields.bidPrices)
        assertEquals(listOf("10.52"), fields.askPrices)
    }

    @Test
    fun extractsOrderBookHandCountsWithoutTreatingPricesAsSizes() {
        val items = listOf(
            detection("买一", 200, 100), detection("10.48", 280, 100), detection("751", 360, 100),
            detection("卖一", 200, 130), detection("10.52", 280, 130), detection("30", 360, 130)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals(listOf("751"), fields.bidVolumesHands)
        assertEquals(listOf("30"), fields.askVolumesHands)
    }

    @Test
    fun extractsInlineOrderBookHandCounts() {
        val items = listOf(
            detection("买一 10.48 751手", 200, 100),
            detection("卖一 10.52 30手", 200, 130)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals(listOf("751"), fields.bidVolumesHands)
        assertEquals(listOf("30"), fields.askVolumesHands)
    }

    @Test
    fun turnoverAmountIsNotMisreadAsTradingVolume() {
        val items = listOf(detection("成交额", 300, 100), detection("1250万", 390, 100))
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals(null, fields.volume)
        assertEquals("12500000", fields.turnover)
    }

    @Test
    fun extractsAuctionAndMarketMetricsOnlyWhenLabelsArePresent() {
        val items = listOf(
            detection("量比", 300, 80), detection("1.35", 390, 80),
            detection("竞价额", 300, 110), detection("1250万", 390, 110),
            detection("换手率", 300, 140), detection("2.6%", 390, 140),
            detection("流通市值", 300, 170), detection("38.5亿", 390, 170),
            detection("涨停次日开盘", 20, 220), detection("-1.25%", 180, 220)
        )
        val (fields, _) = extractor.extract(items, 600, 400)
        assertEquals("1.35", fields.volumeRatio)
        assertEquals("1250", fields.auctionAmountWan)
        assertEquals("2.6%", fields.auctionTurnoverRate)
        assertEquals("38.5", fields.floatMarketCapYi)
        assertEquals("-1.25%", fields.nextDayOpenChangePercent)
    }

    @Test
    fun readsEachPercentageFromItsOwnLabelWhenSeveralShareOneRow() {
        val items = listOf(
            detection("涨跌幅", 20, 100),
            detection("+1.25%", 100, 100),
            detection("换手率", 190, 100),
            detection("2.60%", 270, 100),
            detection("振幅", 360, 100),
            detection("3.80%", 430, 100)
        )
        val (fields, _) = extractor.extract(items, 600, 300)
        assertEquals("1.25%", fields.changePercent)
        assertEquals("2.6%", fields.auctionTurnoverRate)
    }

    @Test
    fun doesNotBorrowPercentageThatAppearsBeforeTheRequestedLabel() {
        val items = listOf(
            detection("换手率", 20, 100),
            detection("2.60%", 100, 100),
            detection("涨跌幅", 190, 100),
            detection("+1.25%", 270, 100)
        )
        val (fields, _) = extractor.extract(items, 600, 300)
        assertEquals("1.25%", fields.changePercent)
        assertEquals("2.6%", fields.auctionTurnoverRate)
    }

    @Test
    fun extractsDateAndExplicitBoardLabelsWithoutGuessing() {
        val items = listOf(
            detection("2027年1月2日", 10, 10),
            detection("浦发银行", 20, 40),
            detection("2连板", 200, 40)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals("2027-01-02", fields.tradeDate)
        assertEquals("否", fields.isFirstBoard)
        assertEquals("2", fields.boardHeight)

        val (missing, _) = extractor.extract(listOf(detection("浦发银行", 20, 40)), 500, 300)
        assertEquals(null, missing.tradeDate)
        assertEquals(null, missing.isFirstBoard)
        assertEquals(null, missing.boardHeight)
    }

    @Test
    fun rejectsImpossibleCalendarDatesInsteadOfNormalizingThem() {
        val (fields, warnings) = extractor.extract(
            listOf(detection("2027年2月31日", 10, 10)), 500, 300
        )
        assertEquals(null, fields.tradeDate)
        assertEquals(true, warnings.contains("日期格式无效，未填入日期字段"))
    }

    @Test
    fun recognizesExplicitFirstBoardAsOneBoard() {
        val (fields, _) = extractor.extract(listOf(detection("首板", 100, 40)), 500, 300)
        assertEquals("是", fields.isFirstBoard)
        assertEquals("1", fields.boardHeight)
    }

    @Test
    fun doesNotUseAnUnlabelledPercentAsChangePercent() {
        val items = listOf(detection("自选股", 10, 10), detection("+9.99%", 300, 100))
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals(null, fields.changePercent)
    }

    private fun detection(text: String, x: Int, y: Int) =
        TextDetection(text, 0.95f, x, y, x + 70, y + 20)
}
