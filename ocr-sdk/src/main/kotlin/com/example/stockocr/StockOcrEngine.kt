package com.example.stockocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class StockOcrEngine private constructor(
    context: Context,
    private val config: StockOcrConfig
) : AutoCloseable {
    private val backend = OnnxOcrBackend(context, config.cpuThreads)
    private val regions = StockRegionLocator()
    private val extractor = StockFieldExtractor()
    private val chartAnalyzer = AuctionChartAnalyzer()
    private val closed = AtomicBoolean(false)

    @Synchronized
    fun recognize(images: List<StockImage>): StockOcrBatchResult {
        check(!closed.get()) { "StockOcrEngine is closed" }
        require(images.size in 1..config.maximumBatchSize) {
            "Batch size must be between 1 and ${config.maximumBatchSize}"
        }
        require(images.map { it.id }.distinct().size == images.size) { "Image ids must be unique" }
        return StockOcrBatchResult(images.map { recognizeOne(it) })
    }

    @Synchronized
    fun recognizeFiles(files: List<File>): StockOcrBatchResult {
        require(files.size in 1..config.maximumBatchSize) {
            "Batch size must be between 1 and ${config.maximumBatchSize}"
        }
        val bitmaps = mutableListOf<StockImage>()
        return try {
            files.forEachIndexed { index, file ->
                require(file.isFile && file.canRead()) { "Image file is not readable: ${file.name}" }
                val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                    ?: throw StockOcrException("Unable to decode image: ${file.name}")
                bitmaps += StockImage(id = "$index-${file.name.ifBlank { "image" }}", bitmap = bitmap)
            }
            recognize(bitmaps)
        } finally {
            bitmaps.forEach { it.bitmap.recycle() }
        }
    }

    private fun recognizeOne(image: StockImage): StockOcrResult {
        val started = System.nanoTime()
        require(!image.bitmap.isRecycled) { "Bitmap ${image.id} is recycled" }
        val primaryProfile = when (config.modelProfile) {
            OcrModelProfile.SMALL -> "small"
            OcrModelProfile.TINY, OcrModelProfile.TINY_WITH_SMALL_FALLBACK -> "tiny"
        }
        var detections = backend.detectAndRecognize(image.bitmap, primaryProfile)
        var fallback = false
        var (fields, warnings) = extractor.extract(detections, image.bitmap.width, image.bitmap.height)
        var confidence = resultConfidence(detections, fields)
        if (config.modelProfile == OcrModelProfile.TINY_WITH_SMALL_FALLBACK &&
            confidence < config.minimumFallbackConfidence
        ) {
            detections = backend.detectAndRecognize(image.bitmap, "small")
            val (smallFields, smallWarnings) = extractor.extract(
                detections,
                image.bitmap.width,
                image.bitmap.height
            )
            val smallConfidence = resultConfidence(detections, smallFields)
            if (smallConfidence > confidence) {
                fields = smallFields
                warnings = smallWarnings
                confidence = smallConfidence
                fallback = true
            }
        }
        val tagged = regions.label(detections, image.bitmap.width, image.bitmap.height)
        return StockOcrResult(
            id = image.id,
            sourceApp = detectSourceApp(tagged, config.app),
            imageWidth = image.bitmap.width,
            imageHeight = image.bitmap.height,
            fields = fields,
            detections = tagged,
            auctionChart = chartAnalyzer.analyze(image.bitmap, config.auctionChartRegion),
            warnings = warnings,
            confidence = confidence,
            usedFallbackModel = fallback,
            elapsedMs = ((System.nanoTime() - started) / 1_000_000.0).roundToInt().toLong()
        )
    }

    private fun resultConfidence(detections: List<TextDetection>, fields: StockFields): Float {
        val textConfidence = if (detections.isEmpty()) 0f else {
            detections.map { it.confidence }.average().toFloat().coerceIn(0f, 1f)
        }
        val populated = listOf(
            fields.stockCode,
            fields.lastPrice,
            fields.changePercent,
            fields.openPrice,
            fields.highPrice,
            fields.lowPrice,
            fields.previousClose
        ).count { it != null }
        val fieldCoverage = populated / 7f
        return (textConfidence * 0.7f + fieldCoverage * 0.3f).coerceIn(0f, 1f)
    }

    private fun detectSourceApp(detections: List<TextDetection>, requested: StockApp): StockApp {
        if (requested != StockApp.AUTO) return requested
        val text = detections.joinToString("") { it.text }
        return when {
            text.contains("同花顺") -> StockApp.TONG_HUASHUN
            text.contains("东方财富") || text.contains("东方财") -> StockApp.EAST_MONEY
            else -> StockApp.AUTO
        }
    }

    @Synchronized
    override fun close() {
        if (closed.compareAndSet(false, true)) backend.close()
    }

    companion object {
        @JvmStatic
        fun getFieldCatalog(): List<StockFieldDefinition> = StockFieldCatalog.all

        @JvmStatic
        @JvmOverloads
        fun create(context: Context, config: StockOcrConfig = StockOcrConfig()): StockOcrEngine =
            StockOcrEngine(context.applicationContext, config)
    }
}
