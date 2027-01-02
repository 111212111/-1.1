package com.example.stockocr

/**
 * Stable, spreadsheet-friendly export for the 36-column workflow. One row is emitted per identified stock.
 *
 * Catalog indexes are one-based. Values are addressed by catalog key so that
 * column ordering remains owned by StockFieldCatalog rather than duplicated.
 * Fields without a validated mapping remain empty.
 */
object StockOcrTsv {
    private val columns = StockFieldCatalog.all.sortedBy { it.index }

    fun encode(batch: StockOcrBatchResult, includeHeader: Boolean = true): String {
        val lines = mutableListOf<String>()
        if (includeHeader) lines += columns.joinToString("\t") { escape(it.name) }
        batch.stockRecords.forEach { stock ->
            val fields = stock.fields
            val orderBook = StockDerivedFields.orderBook(fields)
            val knownValues = mapOf(
                "tradeDate" to fields.tradeDate,
                "stockName" to stock.stockName,
                "stockCode" to stock.stockCode,
                "isFirstBoard" to fields.isFirstBoard,
                "boardHeight" to fields.boardHeight,
                "auctionChangePercent" to stock.auctionChangePercent,
                "volumeRatio" to fields.volumeRatio,
                "auctionAmountWan" to fields.auctionAmountWan,
                "auctionTurnoverRate" to fields.auctionTurnoverRate,
                "bestBidAmountWan" to orderBook.bestBidAmountWan,
                "bestAskAmountWan" to orderBook.bestAskAmountWan,
                "bidAskRatio" to orderBook.bidAskRatio,
                "bidAskAmountDifferenceWan" to orderBook.bidAskAmountDifferenceWan,
                "capitalStrength" to derivedCapitalStrength(
                    fields.volumeRatio,
                    fields.auctionTurnoverRate
                ),
                "floatMarketCapYi" to fields.floatMarketCapYi,
                "closeChangePercent" to stock.closeChangePercent,
                "limitUpSealSuccessRate" to fields.limitUpSealSuccessRate,
                "limitUpCountOneYear" to fields.limitUpCountOneYear,
                "nextDayOpenChangePercent" to fields.nextDayOpenChangePercent,
                "nextDayCloseChangePercent" to fields.nextDayCloseChangePercent,
                "remarks" to stock.warnings.joinToString("；")
            )
            val values = columns.map { column -> escape(knownValues[column.key].orEmpty()) }
            lines += values.joinToString("\t")
        }
        return lines.joinToString("\n")
    }

    /**
     * Rule 4.6 / 5.1: 资金强度 = 竞价换手率(%) × 量比.
     * The percent sign is removed because the displayed percentage number is
     * used directly (e.g. 1.03 × 19.59 = 20.1777).
     */
    private fun derivedCapitalStrength(volumeRatio: String?, turnoverRate: String?): String? =
        runCatching {
            val volume = volumeRatio?.toBigDecimal() ?: return null
            val turnover = turnoverRate?.removeSuffix("%")?.toBigDecimal() ?: return null
            volume.multiply(turnover).stripTrailingZeros().toPlainString()
        }.getOrNull()

    private fun escape(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\t", " ")
        .replace("\r", " ")
        .replace("\n", " ")
}
