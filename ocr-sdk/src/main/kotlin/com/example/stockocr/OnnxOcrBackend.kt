package com.example.stockocr

import android.content.Context
import android.graphics.Bitmap
import ai.onnxruntime.OnnxSequence
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OnnxValue
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

internal class OnnxOcrBackend(
    context: Context,
    private val threads: Int
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val environment = OrtEnvironment.getEnvironment()
    private val sessions = mutableMapOf<Pair<String, String>, OrtSession>()
    private val dictionaries = mutableMapOf<String, List<String>>()

    fun detectAndRecognize(bitmap: Bitmap, profile: String): List<TextDetection> {
        val det = session(profile, "det")
        val boxes = detect(bitmap, det, profile)
        val rec = session(profile, "rec")
        val dictionary = dictionary(profile)
        return boxes.mapNotNull { box ->
            val crop = crop(bitmap, box)
            val (text, confidence) = try {
                recognize(crop, rec, dictionary)
            } finally {
                crop.recycle()
            }
            if (text.isBlank()) null else box.copy(text = text, confidence = confidence)
        }
    }

    private fun session(profile: String, kind: String): OrtSession =
        sessions.getOrPut(profile to kind) {
            val model = assetFile("models/$profile/$kind.onnx")
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(threads)
                setInterOpNumThreads(1)
            }
            try {
                environment.createSession(model.absolutePath, options)
            } finally {
                options.close()
            }
        }

    private fun dictionary(profile: String): List<String> =
        dictionaries.getOrPut(profile) {
            appContext.assets.open("models/$profile/charset.txt").bufferedReader(Charsets.UTF_8)
                .useLines { lines -> lines.toList() + " " }
                .also { require(it.isNotEmpty()) { "Empty character dictionary for $profile model" } }
        }

    private fun assetFile(assetPath: String): File = synchronized(assetInstallLock) {
        val output = File(
            appContext.filesDir,
            "stockocr/${appContext.packageManager.getPackageInfo(appContext.packageName, 0).lastUpdateTime}/$assetPath"
        )
        if (output.isFile && output.length() > 0) return@synchronized output
        output.parentFile?.mkdirs()
        val temporary = File.createTempFile(output.name, ".tmp", output.parentFile)
        try {
            appContext.assets.open(assetPath).use { input ->
                temporary.outputStream().use(input::copyTo)
            }
            check(temporary.length() > 0) { "Empty model asset: $assetPath" }
            check(temporary.renameTo(output)) { "Unable to install model asset: $assetPath" }
        } catch (error: Exception) {
            temporary.delete()
            throw StockOcrException(
                "Missing local model asset '$assetPath'. Run scripts/fetch_models.sh before building.",
                error
            )
        }
        output
    }

    private fun detect(bitmap: Bitmap, session: OrtSession, profile: String): List<TextDetection> {
        val tensorSize = PpOcrInputGeometry.detector(bitmap.width, bitmap.height)
        val targetWidth = tensorSize.width
        val targetHeight = tensorSize.height
        val pixels = normalizedPixels(
            bitmap,
            targetWidth,
            targetHeight,
            targetHeight,
            targetWidth,
            detection = true
        )
        val shape = longArrayOf(1, 3, targetHeight.toLong(), targetWidth.toLong())
        val input = OnnxTensor.createTensor(environment, FloatBuffer.wrap(pixels), shape)
        try {
            session.run(mapOf(session.inputNames.first() to input)).use { result ->
                return withFloatTensorOutput(result[0], "Detection") { output ->
                    val info = output.info as? TensorInfo
                        ?: throw StockOcrException("Detection output is not a tensor with shape metadata")
                    val dims = info.shape
                    if (dims.size < 2) throw StockOcrException("Unexpected detection output shape: ${dims.contentToString()}")
                    val mapHeight = dims[dims.size - 2].toInt()
                    val mapWidth = dims.last().toInt()
                    if (mapWidth <= 0 || mapHeight <= 0) {
                        throw StockOcrException("Detection model returned an empty output map: ${dims.contentToString()}")
                    }
                    val values = FloatArray(mapHeight * mapWidth)
                    output.floatBuffer.get(values)
                    val boxThreshold = if (profile == "tiny") 0.4f else 0.45f
                    connectedTextBoxes(
                        values,
                        mapWidth,
                        mapHeight,
                        bitmap.width,
                        bitmap.height,
                        boxThreshold,
                        unclipRatio = 1.4f
                    )
                }
            }
        } finally {
            input.close()
        }
    }

    private fun recognize(
        bitmap: Bitmap,
        session: OrtSession,
        dictionary: List<String>
    ): Pair<String, Float> {
        val tensorSize = PpOcrInputGeometry.recognition(bitmap.width, bitmap.height)
        val inputWidth = tensorSize.inputWidth
        val inputHeight = tensorSize.height
        val pixels = normalizedPixels(
            bitmap,
            tensorSize.resizedWidth,
            inputHeight,
            inputHeight,
            inputWidth,
            detection = false
        )
        val input = OnnxTensor.createTensor(
            environment,
            FloatBuffer.wrap(pixels),
            longArrayOf(1, 3, inputHeight.toLong(), inputWidth.toLong())
        )
        try {
            session.run(mapOf(session.inputNames.first() to input)).use { result ->
                return withFloatTensorOutput(result[0], "Recognition") { output ->
                    val info = output.info as? TensorInfo
                        ?: throw StockOcrException("Recognition output is not a tensor with shape metadata")
                    val shape = info.shape
                    if (shape.size < 2) {
                        throw StockOcrException("Unexpected recognition output shape: ${shape.contentToString()}")
                    }
                    val timeSteps = shape[shape.size - 2].toInt()
                    val classes = shape.last().toInt()
                    if (timeSteps <= 0 || classes <= 1) {
                        throw StockOcrException("Recognition model returned invalid logits shape: ${shape.contentToString()}")
                    }
                    val logits = FloatArray(timeSteps * classes)
                    output.floatBuffer.get(logits)
                    CtcDecoder.decode(logits, timeSteps, classes, dictionary)
                }
            }
        } finally {
            input.close()
        }
    }

    /**
     * Paddle-exported ONNX graphs can expose a tensor directly or wrap a single
     * tensor in an ONNX sequence. Unwrap that single-element sequence while the
     * parent OrtSession.Result is alive, and close sequence-owned child values
     * explicitly (ONNX Runtime does not close sequence elements for us).
     */
    private fun <T> withFloatTensorOutput(
        value: OnnxValue?,
        stage: String,
        block: (OnnxTensor) -> T
    ): T {
        val output = value ?: throw StockOcrException("$stage model returned no output value")
        return when (output) {
            is OnnxTensor -> block(output)
            is OnnxSequence -> {
                val elements = output.value
                if (elements.size != 1) {
                    throw StockOcrException(
                        "$stage model returned an ONNX sequence with ${elements.size} elements; " +
                            "expected exactly one tensor. Output type=${output.type}, info=${output.info}"
                    )
                }
                val element = elements.single()
                try {
                    withFloatTensorOutput(element, stage, block)
                } finally {
                    element.close()
                }
            }
            else -> throw StockOcrException(
                "$stage model returned unsupported ONNX output type ${output.type}; " +
                    "expected a float tensor or a single-element tensor sequence. " +
                    "Output info=${output.info}"
            )
        }
    }

    private fun normalizedPixels(
        bitmap: Bitmap,
        width: Int,
        height: Int,
        contentHeight: Int,
        contentWidth: Int,
        detection: Boolean
    ): FloatArray {
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val colors = IntArray(width * height)
        scaled.getPixels(colors, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()
        val area = contentHeight * contentWidth
        val data = FloatArray(3 * area)
        for (y in 0 until contentHeight) {
            for (x in 0 until contentWidth) {
                val offset = y * contentWidth + x
                if (x >= width || y >= height) {
                    // PP-OCRv6 RecResizeImg normalizes the image first, then zero-pads.
                    data[offset] = 0f
                    data[area + offset] = 0f
                    data[2 * area + offset] = 0f
                    continue
                }
                val color = colors[y * width + x]
                val red = ((color shr 16) and 0xff) / 255f
                val green = ((color shr 8) and 0xff) / 255f
                val blue = (color and 0xff) / 255f
                if (detection) {
                    data[offset] = (blue - 0.485f) / 0.229f
                    data[area + offset] = (green - 0.456f) / 0.224f
                    data[2 * area + offset] = (red - 0.406f) / 0.225f
                } else {
                    data[offset] = blue * 2f - 1f
                    data[area + offset] = green * 2f - 1f
                    data[2 * area + offset] = red * 2f - 1f
                }
            }
        }
        return data
    }

    private fun connectedTextBoxes(
        probabilities: FloatArray,
        mapWidth: Int,
        mapHeight: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        boxThreshold: Float,
        unclipRatio: Float
    ): List<TextDetection> {
        val visited = BooleanArray(probabilities.size)
        val queue = IntArray(probabilities.size)
        val boxes = mutableListOf<TextDetection>()
        val scaleX = sourceWidth.toFloat() / mapWidth
        val scaleY = sourceHeight.toFloat() / mapHeight
        for (start in probabilities.indices) {
            if (visited[start] || probabilities[start] < 0.2f) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var minX = mapWidth
            var minY = mapHeight
            var maxX = 0
            var maxY = 0
            var score = 0f
            while (head < tail) {
                val current = queue[head++]
                val x = current % mapWidth
                val y = current / mapWidth
                minX = min(minX, x)
                minY = min(minY, y)
                maxX = max(maxX, x)
                maxY = max(maxY, y)
                score += probabilities[current]
                if (x > 0) tail = enqueue(current - 1, probabilities, visited, queue, tail)
                if (x + 1 < mapWidth) tail = enqueue(current + 1, probabilities, visited, queue, tail)
                if (y > 0) tail = enqueue(current - mapWidth, probabilities, visited, queue, tail)
                if (y + 1 < mapHeight) tail = enqueue(current + mapWidth, probabilities, visited, queue, tail)
            }
            val boxWidth = maxX - minX + 1
            val boxHeight = maxY - minY + 1
            if (boxWidth < 3 || boxHeight < 3 || boxWidth > mapWidth * 0.95f) continue
            if (boxHeight > mapHeight * 0.25f || boxWidth / boxHeight.toFloat() > 35f) continue
            val boxScore = score / tail
            if (boxScore < boxThreshold) continue
            // Rectangle approximation of DBPostProcess unclip distance: area * ratio / perimeter.
            val unclipDistance = boxWidth * boxHeight * unclipRatio /
                (2f * (boxWidth + boxHeight))
            val padX = unclipDistance
            val padY = unclipDistance
            boxes += TextDetection(
                text = "",
                confidence = boxScore,
                left = ((minX - padX) * scaleX).toInt().coerceIn(0, sourceWidth - 1),
                top = ((minY - padY) * scaleY).toInt().coerceIn(0, sourceHeight - 1),
                right = ceil((maxX + 1 + padX) * scaleX).toInt().coerceIn(1, sourceWidth),
                bottom = ceil((maxY + 1 + padY) * scaleY).toInt().coerceIn(1, sourceHeight)
            )
        }
        return boxes.sortedWith(compareBy<TextDetection> { it.top }.thenBy { it.left }).take(3000)
    }

    private fun enqueue(
        index: Int,
        probabilities: FloatArray,
        visited: BooleanArray,
        queue: IntArray,
        tail: Int
    ): Int {
        if (!visited[index] && probabilities[index] >= 0.2f) {
            visited[index] = true
            queue[tail] = index
            return tail + 1
        }
        return tail
    }

    private fun crop(bitmap: Bitmap, box: TextDetection): Bitmap {
        val left = box.left.coerceIn(0, bitmap.width - 1)
        val top = box.top.coerceIn(0, bitmap.height - 1)
        val width = (box.right - left).coerceIn(1, bitmap.width - left)
        val height = (box.bottom - top).coerceIn(1, bitmap.height - top)
        return Bitmap.createBitmap(bitmap, left, top, width, height)
    }

    override fun close() {
        sessions.values.forEach(OrtSession::close)
        sessions.clear()
    }

    private companion object {
        val assetInstallLock = Any()
    }
}
