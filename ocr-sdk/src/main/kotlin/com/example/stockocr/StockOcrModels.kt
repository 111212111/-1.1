package com.example.stockocr

import android.graphics.Bitmap

enum class AuctionBarColor { RED, GREEN, NONE }

data class NormalizedRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(listOf(left, top, right, bottom).all { it.isFinite() && it in 0f..1f })
        require(left < right && top < bottom)
    }
    companion object { val DEFAULT_AUCTION_CHART = NormalizedRect(0.02f, 0.20f, 0.52f, 0.88f) }
}

data class AuctionChartSample(val x: Float, val lineY: Float?, val barHeight: Float, val barColor: AuctionBarColor)

data class AuctionChartTrace(
    val region: NormalizedRect, val pixelWidth: Int, val pixelHeight: Int,
    val samples: List<AuctionChartSample>, val lineCoverage: Float, val barCoverage: Float,
    val warnings: List<String>
)

enum class StockApp { AUTO, TONG_HUASHUN, EAST_MONEY }
enum class StockImagePhase { MORNING, CLOSE }
enum class OcrModelProfile { TINY, SMALL, TINY_WITH_SMALL_FALLBACK }
enum class OcrRegion { HEADER, CHART, QUOTE_PANEL, ORDER_BOOK, OTHER }

data class StockOcrConfig(
    val modelProfile: OcrModelProfile = OcrModelProfile.TINY_WITH_SMALL_FALLBACK,
    val app: StockApp = StockApp.AUTO,
    val cpuThreads: Int = 4,
    val minimumFallbackConfidence: Float = 0.78f,
    val maximumBatchSize: Int = 40,
    val auctionChartRegion: NormalizedRect = NormalizedRect.DEFAULT_AUCTION_CHART
) {
    init {
        require(cpuThreads > 0)
        require(minimumFallbackConfidence in 0f..1f)
        require(maximumBatchSize in 1..40)
    }
}

data class StockImage(
    val id: String,
    val bitmap: Bitmap,
    val phase: StockImagePhase = StockImagePhase.MORNING,
    val sourceAppHint: StockApp = StockApp.AUTO
)

data class TextDetection(
    val text: String, val confidence: Float,
    val left: Int, val top: Int, val right: Int, val bottom: Int,
    val region: OcrRegion = OcrRegion.OTHER
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class StockOcrResult(
    val id: String,
    val sourceApp: StockApp,
    val imageWidth: Int,
    val imageHeight: Int,
    val fields: StockFields,
    val detections: List<TextDetection>,
    val auctionChart: AuctionChartTrace?,
    val warnings: List<String>,
    val confidence: Float,
    val usedFallbackModel: Boolean,
    val elapsedMs: Long,
    val phase: StockImagePhase = StockImagePhase.MORNING
)

data class StockFields(
    val stockCode: String? = null,
    val stockName: String? = null,
    val lastPrice: String? = null,
    val changePercent: String? = null,
    val openPrice: String? = null,
    val highPrice: String? = null,
    val lowPrice: String? = null,
    val previousClose: String? = null,
    val volume: String? = null,
    val turnover: String? = null,
    val bidPrices: List<String?> = emptyList(),
    val askPrices: List<String?> = emptyList(),
    val auctionTime: String? = null,
    val volumeRatio: String? = null,
    val auctionAmountWan: String? = null,
    val auctionTurnoverRate: String? = null,
    val floatMarketCapYi: String? = null,
    val limitUpSealSuccessRate: String? = null,
    val limitUpCountOneYear: String? = null,
    val nextDayOpenChangePercent: String? = null,
    val nextDayCloseChangePercent: String? = null,
    val tradeDate: String? = null,
    val isFirstBoard: String? = null,
    val boardHeight: String? = null,
    val bidVolumesHands: List<String?> = emptyList(),
    val askVolumesHands: List<String?> = emptyList()
)

data class StockOcrStockRecord(
    val stockCode: String?,
    val stockName: String?,
    val fields: StockFields,
    val auctionChangePercent: String?,
    val closeChangePercent: String?,
    val morningImageIds: List<String>,
    val closeImageIds: List<String>,
    val warnings: List<String>
)

data class StockOcrBatchResult(val results: List<StockOcrResult>) {
    val stockRecords: List<StockOcrStockRecord> get() = StockOcrAggregator.aggregate(results)
    fun toJson(): String = StockOcrJson.encode(this)
    fun toTsv(includeHeader: Boolean = true): String = StockOcrTsv.encode(this, includeHeader)
}

class StockOcrException(message: String, cause: Throwable? = null) : Exception(message, cause)
