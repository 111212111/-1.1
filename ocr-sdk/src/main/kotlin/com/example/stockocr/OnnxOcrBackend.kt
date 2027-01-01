package com.example.stockocr

import android.content.Context
import android.graphics.Bitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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
        val boxes = detect(bitmap, det)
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

    private fun detect(bitmap: Bitmap, session: OrtSession): List<TextDetection> {
        val scale = min(1f, 1280f / max(bitmap.width, bitmap.height))
        val targetWidth = max(32, (bitmap.width * scale).toInt() / 32 * 32)
        val targetHeight = max(32, (bitmap.height * scale).toInt() / 32 * 32)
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
                val output = result[0].value as? OnnxTensor
                    ?: throw StockOcrException("Detection model returned a non-tensor output")
                val info = output.info as TensorInfo
                val dims = info.shape
                if (dims.size < 2) throw StockOcrException("Unexpected detection output shape")
                val mapHeight = dims[dims.size - 2].toInt()
                val mapWidth = dims.last().toInt()
                if (mapWidth <= 0 || mapHeight <= 0) {
                    throw StockOcrException("Detection model returned an empty output map")
                }
                val values = FloatArray(mapHeight * mapWidth)
                output.floatBuffer.get(values)
                return connectedTextBoxes(values, mapWidth, mapHeight, bitmap.width, bitmap.height)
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
        val inputWidth = 320
        val inputHeight = 48
        val width = min(
            inputWidth,
            max(1, (bitmap.width * inputHeight.toFloat() / bitmap.height).roundToInt())
        )
        val pixels = normalizedPixels(bitmap, width, inputHeight, inputHeight, inputWidth, detection = false)
        val input = OnnxTensor.createTensor(
            environment,
            FloatBuffer.wrap(pixels),
            longArrayOf(1, 3, inputHeight.toLong(), inputWidth.toLong())
        )
        try {
            session.run(mapOf(session.inputNames.first() to input)).use { result ->
                val output = result[0].value as? OnnxTensor
                    ?: throw StockOcrException("Recognition model returned a non-tensor output")
                val info = output.info as TensorInfo
                val timeSteps = info.shape[info.shape.size - 2].toInt()
                val classes = info.shape.last().toInt()
                val logits = FloatArray(timeSteps * classes)
                output.floatBuffer.get(logits)
                return ctcDecode(logits, timeSteps, classes, dictionary)
            }
        } finally {
            input.close()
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
                val color = if (x < width && y < height) colors[y * width + x] else 0xff000000.toInt()
                val offset = y * contentWidth + x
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
        sourceHeight: Int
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
            val padX = boxWidth * 0.09f
            val padY = boxHeight * 0.09f
            boxes += TextDetection(
                text = "",
                confidence = score / tail,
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

    private fun ctcDecode(
        logits: FloatArray,
        timeSteps: Int,
        classes: Int,
        dictionary: List<String>
    ): Pair<String, Float> {
        val text = StringBuilder()
        var previous = -1
        var confidenceTotal = 0f
        var emitted = 0
        for (step in 0 until timeSteps) {
            val offset = step * classes
            var best = 0
            var bestValue = Float.NEGATIVE_INFINITY
            for (classIndex in 0 until classes) {
                val value = logits[offset + classIndex]
                if (value > bestValue) {
                    best = classIndex
                    bestValue = value
                }
            }
            if (best != 0 && best != previous) {
                val token = dictionary.getOrNull(best - 1)
                if (token != null) {
                    text.append(token)
                    var sum = 0.0
                    for (classIndex in 0 until classes) {
                        sum += kotlin.math.exp((logits[offset + classIndex] - bestValue).toDouble())
                    }
                    val probability = if (bestValue in 0f..1f && sum in 0.95..1.05) {
                        bestValue
                    } else {
                        (1.0 / sum).toFloat()
                    }
                    confidenceTotal += probability
                    emitted++
                }
            }
            previous = best
        }
        return text.toString() to if (emitted == 0) 0f else confidenceTotal / emitted
    }

    override fun close() {
        sessions.values.forEach(OrtSession::close)
        sessions.clear()
    }

    private companion object {
        val assetInstallLock = Any()
    }
}
