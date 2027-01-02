package com.example.stockocr

import java.math.BigDecimal
import java.math.RoundingMode

data class OrderBookDerivedMetrics(
    val bestBidAmountWan: String?,
    val bestAskAmountWan: String?,
    val bidAskRatio: String?,
    val bidAskAmountDifferenceWan: String?
)

/**
 * Deterministic conversions only. One hand is 100 shares; amount in 万元 is
 * price × hands / 100. Missing first-level inputs are never inferred.
 */
object StockDerivedFields {
    fun orderBook(fields: StockFields): OrderBookDerivedMetrics {
        val bidAmount = amountWan(fields.bidPrices.firstOrNull(), fields.bidVolumesHands.firstOrNull())
        val askAmount = amountWan(fields.askPrices.firstOrNull(), fields.askVolumesHands.firstOrNull())
        val ratio = if (bidAmount != null && askAmount != null && askAmount.signum() > 0) {
            bidAmount.divide(askAmount, 8, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        } else null
        val difference = if (bidAmount != null && askAmount != null) {
            bidAmount.subtract(askAmount).stripTrailingZeros().toPlainString()
        } else null
        return OrderBookDerivedMetrics(
            bestBidAmountWan = bidAmount?.stripTrailingZeros()?.toPlainString(),
            bestAskAmountWan = askAmount?.stripTrailingZeros()?.toPlainString(),
            bidAskRatio = ratio,
            bidAskAmountDifferenceWan = difference
        )
    }

    private fun amountWan(price: String?, hands: String?): BigDecimal? = runCatching {
        val p = price?.toBigDecimal() ?: return null
        val h = hands?.toBigDecimal() ?: return null
        if (p.signum() <= 0 || h.signum() < 0) return null
        p.multiply(h).divide(BigDecimal("100"))
    }.getOrNull()
}
