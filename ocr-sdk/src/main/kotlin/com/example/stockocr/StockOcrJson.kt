package com.example.stockocr

import org.json.JSONArray
import org.json.JSONObject

internal object StockOcrJson {
    fun encode(batch: StockOcrBatchResult): String = JSONObject()
        .put("schemaVersion", "1.0")
        .put("results", JSONArray().apply {
            batch.results.forEach { result ->
                put(JSONObject()
                    .put("id", result.id)
                    .put("sourceApp", result.sourceApp.name)
                    .put("image", JSONObject()
                        .put("width", result.imageWidth)
                        .put("height", result.imageHeight))
                    .put("fields", fields(result.fields))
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
        .put("auctionTime", value.auctionTime ?: JSONObject.NULL)
}
