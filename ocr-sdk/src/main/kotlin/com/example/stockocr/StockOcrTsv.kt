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
            val knownValues = mapOf(
                "stockName" to stock.stockName,
                "stockCode" to stock.stockCode,
                "auctionChangePercent" to stock.auctionChangePercent,
                "closeChangePercent" to stock.closeChangePercent,
                "volumeRatio" to stock.fields.volumeRatio,
                "auctionAmountWan" to stock.fields.auctionAmountWan,
                "auctionTurnoverRate" to stock.fields.auctionTurnoverRate,
                "floatMarketCapYi" to stock.fields.floatMarketCapYi,
                "limitUpSealSuccessRate" to stock.fields.limitUpSealSuccessRate,
                "limitUpCountOneYear" to stock.fields.limitUpCountOneYear,
                "nextDayOpenChangePercent" to stock.fields.nextDayOpenChangePercent,
                "nextDayCloseChangePercent" to stock.fields.nextDayCloseChangePercent,
                "remarks" to stock.warnings.joinToString("；"),
                "capitalStrength" to derivedCapitalStrength(stock.fields.volumeRatio, stock.fields.auctionTurnoverRate)
            )
            val values = columns.map { column -> escape(knownValues[column.key].orEmpty()) }
            lines += values.joinToString("\t")
        }
        return lines.joinToString("\n")
    }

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
