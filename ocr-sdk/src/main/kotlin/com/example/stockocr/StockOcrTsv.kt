package com.example.stockocr

/**
 * Stable, spreadsheet-friendly export for the 36-column workflow.
 *
 * Values not present in the OCR contract remain empty. This exporter never
 * substitutes ordinary quote fields for auction-specific values and never
 * invents rule-engine or post-close judgments.
 */
object StockOcrTsv {
    private val columns = StockFieldCatalog.all.sortedBy { it.index }

    fun encode(batch: StockOcrBatchResult, includeHeader: Boolean = true): String {
        val lines = mutableListOf<String>()
        if (includeHeader) lines += columns.joinToString("\t") { escape(it.name) }
        batch.results.forEach { result ->
            val values = MutableList<String?>(36) { null }
            values[1] = result.fields.stockName
            values[2] = result.fields.stockCode
            // No other fields are exported until their exact source mapping is
            // available and validated. In particular, quote change is not
            // silently treated as auction change.
            lines += values.joinToString("\t") { escape(it.orEmpty()) }
        }
        return lines.joinToString("\n")
    }

    private fun escape(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\t", " ")
        .replace("\r", " ")
        .replace("\n", " ")
}
