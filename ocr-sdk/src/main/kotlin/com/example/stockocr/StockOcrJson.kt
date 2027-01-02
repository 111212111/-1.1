package com.example.stockocr

import org.json.JSONArray
import org.json.JSONObject

internal object StockOcrJson {
    fun encode(batch: StockOcrBatchResult): String = JSONObject()
        .put("schemaVersion", "1.2")
        .put("stocks", JSONArray().apply {
            batch.stockRecords.forEach { stock ->
                put(JSONObject()
                    .put("stockCode", stock.stockCode ?: JSONObject.NULL)
                    .put("stockName", stock.stockName ?: JSONObject.NULL)
                    .put("auctionChangePercent", stock.auctionChangePercent ?: JSONObject.NULL)
                    .put("closeChangePercent", stock.closeChangePercent ?: JSONObject.NULL)
                    .put("morningImageIds", JSONArray(stock.morningImageIds))
                    .put("closeImageIds", JSONArray(stock.closeImageIds))
                    .put("warnings", JSONArray(stock.warnings))
                    .put("orderBookDerived", JSONObject().apply {
                        val metrics = StockDerivedFields.orderBook(stock.fields)
                        put("bestBidAmountWan", metrics.bestBidAmountWan ?: JSONObject.NULL)
                        put("bestAskAmountWan", metrics.bestAskAmountWan ?: JSONObject.NULL)
                        put("bidAskRatio", metrics.bidAskRatio ?: JSONObject.NULL)
                        put("bidAskAmountDifferenceWan", metrics.bidAskAmountDifferenceWan ?: JSONObject.NULL)
                    }))
            }
        })
        .put("results", JSONArray().apply {
            batch.results.forEach { result ->
                put(JSONObject()
                    .put("id", result.id)
                    .put("sourceApp", result.sourceApp.name)
                    .put("phase", result.phase.name)
                    .put("image", JSONObject()
                        .put("width", result.imageWidth)
                        .put("height", result.imageHeight))
                    .put("fields", fields(result.fields))
                    .put("auctionChart", result.auctionChart?.let { chart ->
                        JSONObject()
                            .put("region", JSONObject()
                                .put("left", chart.region.left).put("top", chart.region.top)
                                .put("right", chart.region.right).put("bottom", chart.region.bottom))
                            .put("pixelWidth", chart.pixelWidth).put("pixelHeight", chart.pixelHeight)
                            .put("lineCoverage", chart.lineCoverage).put("barCoverage", chart.barCoverage)
                            .put("samples", JSONArray().apply {
                                chart.samples.forEach { sample ->
                                    put(JSONObject().put("x", sample.x)
                                        .put("lineY", sample.lineY ?: JSONObject.NULL)
                                        .put("barHeight", sample.barHeight)
                                        .put("barColor", sample.barColor.name))
                                }
                            })
                            .put("warnings", JSONArray(chart.warnings))
                    } ?: JSONObject.NULL)
                    .put("detections", JSONArray().apply {
                        result.detections.forEach { detection ->
                            put(JSONObject()
                                .put("text", detection.text)
                                .put("confidence", detection.confidence)
                                .put("region", detection.region.name)
                                .put("box", JSONArray(listOf(
                                    detection.left,
                                    detection.top,
                                    detection.right,
                                    detection.bottom
                                ))))
                        }
                    })
                    .put("warnings", JSONArray(result.warnings))
                    .put("confidence", result.confidence)
                    .put("usedFallbackModel", result.usedFallbackModel)
                    .put("elapsedMs", result.elapsedMs))
            }
        })
        .toString()

    private fun fields(value: StockFields) = JSONObject()
        .put("stockCode", value.stockCode ?: JSONObject.NULL)
        .put("stockName", value.stockName ?: JSONObject.NULL)
        .put("lastPrice", value.lastPrice ?: JSONObject.NULL)
        .put("changePercent", value.changePercent ?: JSONObject.NULL)
        .put("openPrice", value.openPrice ?: JSONObject.NULL)
        .put("highPrice", value.highPrice ?: JSONObject.NULL)
        .put("lowPrice", value.lowPrice ?: JSONObject.NULL)
        .put("previousClose", value.previousClose ?: JSONObject.NULL)
        .put("volume", value.volume ?: JSONObject.NULL)
        .put("turnover", value.turnover ?: JSONObject.NULL)
        .put("bidPrices", JSONArray(value.bidPrices))
        .put("askPrices", JSONArray(value.askPrices))
        .put("bidVolumesHands", JSONArray(value.bidVolumesHands))
        .put("askVolumesHands", JSONArray(value.askVolumesHands))
        .put("auctionTime", value.auctionTime ?: JSONObject.NULL)
        .put("volumeRatio", value.volumeRatio ?: JSONObject.NULL)
        .put("auctionAmountWan", value.auctionAmountWan ?: JSONObject.NULL)
        .put("auctionTurnoverRate", value.auctionTurnoverRate ?: JSONObject.NULL)
        .put("floatMarketCapYi", value.floatMarketCapYi ?: JSONObject.NULL)
        .put("limitUpSealSuccessRate", value.limitUpSealSuccessRate ?: JSONObject.NULL)
        .put("limitUpCountOneYear", value.limitUpCountOneYear ?: JSONObject.NULL)
        .put("nextDayOpenChangePercent", value.nextDayOpenChangePercent ?: JSONObject.NULL)
        .put("nextDayCloseChangePercent", value.nextDayCloseChangePercent ?: JSONObject.NULL)
        .put("tradeDate", value.tradeDate ?: JSONObject.NULL)
        .put("isFirstBoard", value.isFirstBoard ?: JSONObject.NULL)
        .put("boardHeight", value.boardHeight ?: JSONObject.NULL)
}
