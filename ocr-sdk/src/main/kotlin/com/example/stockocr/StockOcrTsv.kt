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
                "closeChangePercent" to stock.closeChangePercent
            )
            val values = columns.map { column -> escape(knownValues[column.key].orEmpty()) }
            lines += values.joinToString("\t")
        }
        return lines.joinToString("\n")
    }

    private fun escape(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\t", " ")
        .replace("\r", " ")
        .replace("\n", " ")
}
