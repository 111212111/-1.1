package com.example.stockocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import com.paddle.ocr.EngineConfig
import com.paddle.ocr.PaddleOCR
import com.paddle.ocr.PaddleOCRConfig
import com.paddle.ocr.model.OCRRunResult
import org.opencv.android.OpenCVLoader
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Stock-specific adapter over the official PaddleOCR Android SDK.
 *
 * The public API remains synchronous for compatibility. Call it from a worker
 * thread; the underlying PaddleOCR SDK dispatches model loading and inference to IO.
 */
class StockOcrEngine private constructor(
    context: Context,
    private val config: StockOcrConfig
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val primaryProfile = when (config.modelProfile) {
        OcrModelProfile.SMALL -> "small"
        OcrModelProfile.TINY, OcrModelProfile.TINY_WITH_SMALL_FALLBACK -> "tiny"
    }
    private val primaryOcr: PaddleOCR = createPaddleEngine(appContext, primaryProfile, config.cpuThreads)
    @Volatile private var fallbackOcr: PaddleOCR? = null
    private val regions = StockRegionLocator()
    private val extractor = StockFieldExtractor()
    private val chartAnalyzer = AuctionChartAnalyzer()
    private val imageQualityAnalyzer = StockImageQualityAnalyzer()
    private val closed = AtomicBoolean(false)

    @Synchronized
    fun recognize(images: List<StockImage>): StockOcrBatchResult {
        check(!closed.get()) { "StockOcrEngine is closed" }
        require(images.size in 1..config.maximumBatchSize) {
            "Image count must be between 1 and ${config.maximumBatchSize}"
        }
        require(images.map { it.id }.distinct().size == images.size) { "Image ids must be unique" }
        return StockOcrBatchResult(images.map { recognizeOne(it) })
    }

    @Synchronized
    fun recognizeFiles(files: List<File>): StockOcrBatchResult {
        check(!closed.get()) { "StockOcrEngine is closed" }
        require(files.size in 1..config.maximumBatchSize) {
            "Batch size must be between 1 and ${config.maximumBatchSize}"
        }
        // Decode and release each file independently. Never retain a batch of
        // full-resolution Bitmaps while processing the remaining screenshots.
        val results = files.mapIndexed { index, file ->
            require(file.isFile && file.canRead()) { "Image file is not readable: ${file.name}" }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                ?: throw StockOcrException("Unable to decode image: ${file.name}")
            try {
                recognizeOne(
                    StockImage(
                        id = "$index-${file.name.ifBlank { "image" }}",
                        bitmap = bitmap
                    )
                )
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
        return StockOcrBatchResult(results)
    }

    private fun recognizeOne(image: StockImage): StockOcrResult {
        val started = System.nanoTime()
        require(!image.bitmap.isRecycled) { "Bitmap ${image.id} is recycled" }

        val qualityWarnings = imageQualityAnalyzer.inspect(image.bitmap)
        val primaryResult = runOfficial(primaryOcr, image.bitmap)
        var detections = primaryResult.toStockDetections(image.bitmap.width, image.bitmap.height)
        var (fields, warnings) = extractor.extract(detections, image.bitmap.width, image.bitmap.height)
        var confidence = resultConfidence(detections, fields)
        var fallback = false

        if (config.modelProfile == OcrModelProfile.TINY_WITH_SMALL_FALLBACK &&
            confidence < config.minimumFallbackConfidence
        ) {
            val small = fallbackOcr ?: synchronized(this) {
                fallbackOcr ?: createPaddleEngine(appContext, "small", config.cpuThreads)
                    .also { fallbackOcr = it }
            }
            val smallRaw = runOfficial(small, image.bitmap)
            val smallDetections = smallRaw.toStockDetections(image.bitmap.width, image.bitmap.height)
            val (smallFields, smallWarnings) = extractor.extract(
                smallDetections,
                image.bitmap.width,
                image.bitmap.height
            )
            val smallConfidence = resultConfidence(smallDetections, smallFields)
            if (smallConfidence > confidence) {
                detections = smallDetections
                fields = smallFields
                warnings = smallWarnings
                confidence = smallConfidence
                fallback = true
            }
        }

        val tagged = regions.label(detections, image.bitmap.width, image.bitmap.height)
        val chartTrace = chartAnalyzer.analyze(image.bitmap, config.auctionChartRegion)
        // Surface chart-quality warnings at the same level as OCR warnings so
        // batch summaries and history warning counts do not silently omit them.
        warnings = (warnings + qualityWarnings + chartTrace.warnings).distinct()
        return StockOcrResult(
            id = image.id,
            sourceApp = image.sourceAppHint.takeIf { it != StockApp.AUTO }
                ?: detectSourceApp(tagged, config.app),
            imageWidth = image.bitmap.width,
            imageHeight = image.bitmap.height,
            fields = fields,
            detections = tagged,
            auctionChart = chartTrace,
            warnings = warnings,
            confidence = confidence,
            usedFallbackModel = fallback,
            elapsedMs = ((System.nanoTime() - started) / 1_000_000.0).roundToInt().toLong(),
            phase = image.phase
        )
    }

    private fun runOfficial(engine: PaddleOCR, bitmap: Bitmap): OCRRunResult =
        runBlocking { engine.recognize(bitmap) }

    private fun OCRRunResult.toStockDetections(imageWidth: Int, imageHeight: Int): List<TextDetection> =
        results.mapNotNull { item ->
            val points = item.box.points
            if (points.size != 4) return@mapNotNull null
            val left = floor(points.minOf { it.x }.toDouble()).toInt().coerceIn(0, imageWidth - 1)
            val top = floor(points.minOf { it.y }.toDouble()).toInt().coerceIn(0, imageHeight - 1)
            val right = ceil(points.maxOf { it.x }.toDouble()).toInt().coerceIn(left + 1, imageWidth)
            val bottom = ceil(points.maxOf { it.y }.toDouble()).toInt().coerceIn(top + 1, imageHeight)
            if (item.text.isBlank()) null else TextDetection(
                text = item.text,
                confidence = item.confidence.coerceIn(0f, 1f),
                left = left,
                top = top,
                right = right,
                bottom = bottom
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
        if (closed.compareAndSet(false, true)) {
            runBlocking {
                try {
                    primaryOcr.release()
                } finally {
                    fallbackOcr?.release()
                    fallbackOcr = null
                }
            }
        }
    }

    companion object {
        @JvmStatic
        fun getFieldCatalog(): List<StockFieldDefinition> = StockFieldCatalog.all

        private fun createPaddleEngine(
            context: Context,
            profile: String,
            threads: Int
        ): PaddleOCR {
            val openCvLoaded = try {
                OpenCVLoader.initLocal()
            } catch (error: UnsatisfiedLinkError) {
                throw IllegalStateException(
                    "OpenCV native load failed: ${error.message}; " +
                        "supportedAbis=${Build.SUPPORTED_ABIS.joinToString()}; " +
                        "nativeLibraryDir=${context.applicationInfo.nativeLibraryDir}",
                    error
                )
            }
            check(openCvLoaded) {
                "OpenCVLoader.initLocal() returned false; " +
                    "supportedAbis=${Build.SUPPORTED_ABIS.joinToString()}; " +
                    "nativeLibraryDir=${context.applicationInfo.nativeLibraryDir}"
            }
            val root = "models/$profile/"
            return runBlocking {
                PaddleOCR.create(
                    context = context,
                    config = PaddleOCRConfig(),
                    engineConfig = EngineConfig(numThreads = threads),
                    detModelAssetPath = root + "det.onnx",
                    recModelAssetPath = root + "rec.onnx",
                    recConfigAssetPath = root + "rec-inference.yml"
                )
            }
        }

        @JvmStatic
        @JvmOverloads
        fun create(context: Context, config: StockOcrConfig = StockOcrConfig()): StockOcrEngine =
            StockOcrEngine(context.applicationContext, config)
    }
}
