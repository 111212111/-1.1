package com.example.stockocr

enum class StockFieldHandling {
    OCR_VISIBLE,
    DETERMINISTIC_DERIVED,
    ENGINE_REQUIRED,
    USER_INPUT,
    POST_CLOSE
}

enum class StockFieldSource {
    SCREENSHOT,
    AUCTION_TICKS,
    DERIVED_FROM_SCREENSHOT,
    RULE_ENGINE,
    USER_SUPPLIED,
    CLOSE_SCREENSHOT,
    MIXED
}

data class StockFieldDefinition(
    val index: Int,
    val key: String,
    val name: String,
    val source: StockFieldSource,
    val handling: StockFieldHandling
)

/**
 * The authoritative 36-column data contract used by the user's auction workflow.
 * This catalog describes ownership only; it does not implement trading judgments.
 */
object StockFieldCatalog {
    const val VERSION = "36.1"

    val all: List<StockFieldDefinition> = listOf(
        field(1, "tradeDate", "日期", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(2, "stockName", "股票", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(3, "stockCode", "代码", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(4, "isFirstBoard", "是否首板", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(5, "boardHeight", "连板高度", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(6, "officialPattern", "官方形态", StockFieldSource.RULE_ENGINE, StockFieldHandling.ENGINE_REQUIRED),
        field(7, "conditionOneResult", "条件一结果", StockFieldSource.RULE_ENGINE, StockFieldHandling.ENGINE_REQUIRED),
        field(8, "priceCenterDownAt0924", "9:24价格重心是否下移", StockFieldSource.AUCTION_TICKS, StockFieldHandling.ENGINE_REQUIRED),
        field(9, "instantHighAt0925", "9:25是否瞬间抢高", StockFieldSource.AUCTION_TICKS, StockFieldHandling.ENGINE_REQUIRED),
        field(10, "sharpDropOver3Percent", "是否急跌超过3%", StockFieldSource.AUCTION_TICKS, StockFieldHandling.ENGINE_REQUIRED),
        field(11, "conditionOneEvidence", "条件一判定来源", StockFieldSource.RULE_ENGINE, StockFieldHandling.ENGINE_REQUIRED),
        field(12, "auctionChangePercent", "竞价涨幅", StockFieldSource.DERIVED_FROM_SCREENSHOT, StockFieldHandling.DETERMINISTIC_DERIVED),
        field(13, "volumeRatio", "量比", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(14, "auctionAmountWan", "竞价额(万)", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(15, "auctionTurnoverRate", "竞价换手率", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(16, "capitalStrength", "资金强度", StockFieldSource.DERIVED_FROM_SCREENSHOT, StockFieldHandling.DETERMINISTIC_DERIVED),
        field(17, "floatMarketCapYi", "流通市值(亿)", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(18, "bestBidAmountWan", "买一金额(万)", StockFieldSource.DERIVED_FROM_SCREENSHOT, StockFieldHandling.DETERMINISTIC_DERIVED),
        field(19, "bestAskAmountWan", "卖一金额(万)", StockFieldSource.DERIVED_FROM_SCREENSHOT, StockFieldHandling.DETERMINISTIC_DERIVED),
        field(20, "bidAskRatio", "买卖倍率", StockFieldSource.DERIVED_FROM_SCREENSHOT, StockFieldHandling.DETERMINISTIC_DERIVED),
        field(21, "lastAuctionPriceDelta", "末根价差", StockFieldSource.AUCTION_TICKS, StockFieldHandling.DETERMINISTIC_DERIVED),
        field(22, "tailPushRate", "尾段推动率", StockFieldSource.AUCTION_TICKS, StockFieldHandling.DETERMINISTIC_DERIVED),
        field(23, "bidAskAmountDifferenceWan", "买卖金额差", StockFieldSource.DERIVED_FROM_SCREENSHOT, StockFieldHandling.DETERMINISTIC_DERIVED),
        field(24, "fakeOrderJudgment", "假托单", StockFieldSource.RULE_ENGINE, StockFieldHandling.ENGINE_REQUIRED),
        field(25, "primaryCode", "Primary", StockFieldSource.RULE_ENGINE, StockFieldHandling.ENGINE_REQUIRED),
        field(26, "secondaryCode", "Secondary", StockFieldSource.RULE_ENGINE, StockFieldHandling.ENGINE_REQUIRED),
        field(27, "morningTier", "早盘梯队", StockFieldSource.RULE_ENGINE, StockFieldHandling.ENGINE_REQUIRED),
        field(28, "closeChangePercent", "收盘涨幅", StockFieldSource.CLOSE_SCREENSHOT, StockFieldHandling.POST_CLOSE),
        field(29, "limitUp", "是否涨停", StockFieldSource.CLOSE_SCREENSHOT, StockFieldHandling.POST_CLOSE),
        field(30, "resultAttribution", "结果归因", StockFieldSource.RULE_ENGINE, StockFieldHandling.POST_CLOSE),
        field(31, "auctionToPreviousDayRatio", "竞昨比", StockFieldSource.USER_SUPPLIED, StockFieldHandling.USER_INPUT),
        field(32, "limitUpSealSuccessRate", "封板成功率(%)", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(33, "limitUpCountOneYear", "近一年涨停次数", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(34, "nextDayOpenChangePercent", "涨停次日开盘(%)", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(35, "nextDayCloseChangePercent", "涨停次日收盘(%)", StockFieldSource.SCREENSHOT, StockFieldHandling.OCR_VISIBLE),
        field(36, "remarks", "备注", StockFieldSource.MIXED, StockFieldHandling.OCR_VISIBLE)
    )

    private fun field(
        index: Int,
        key: String,
        name: String,
        source: StockFieldSource,
        handling: StockFieldHandling
    ) = StockFieldDefinition(index, key, name, source, handling)
}
