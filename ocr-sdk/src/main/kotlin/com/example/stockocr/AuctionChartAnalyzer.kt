package com.example.stockocr

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Raw pixel geometry extractor. It does not infer price, time, intent, or trading signals. */
internal class AuctionChartAnalyzer(private val maximumSamples: Int = 240) {
    init { require(maximumSamples >= 16) }

    fun analyze(bitmap: Bitmap, region: NormalizedRect): AuctionChartTrace {
        val left = (region.left * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val top = (region.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        val right = ceil(region.right * bitmap.width).toInt().coerceIn(left + 1, bitmap.width)
        val bottom = ceil(region.bottom * bitmap.height).toInt().coerceIn(top + 1, bitmap.height)
        val width = right - left
        val height = bottom - top
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)
        return analyzePixels(pixels, width, height, region)
    }

    internal fun analyzePixels(pixels: IntArray, width: Int, height: Int, region: NormalizedRect): AuctionChartTrace {
        require(width > 0 && height > 0 && pixels.size == width * height)
        val background = borderLuma(pixels, width, height)
        val columns = ArrayList<Sample>(width)
        var lineCount = 0
        var barCount = 0
        var previousY: Int? = null
        var missingCurveColumns = 0

        for (x in 0 until width) {
            var chosenY: Int? = null
            var chosenScore = Float.NEGATIVE_INFINITY
            var redRun = 0
            var greenRun = 0
            var maxRed = 0
            var maxGreen = 0

            for (y in 0 until height) {
                val color = pixels[y * width + x]
                val rank = lineRank(color, background)
                if (rank > 0 && hasHorizontalSupport(pixels, width, height, x, y, background)) {
                    // A curve pixel must connect to a similarly colored pixel in
                    // an adjacent column. This rejects isolated vertical UI marks
                    // even when they appear before the first tracked curve point.
                    val maximumStep = max(3, height / 8)
                    val distance = previousY?.let { abs(y - it) }
                    if (distance == null || distance <= maximumStep) {
                        val continuity = distance?.let {
                            1f - min(1f, it.toFloat() / maximumStep)
                        } ?: 0f
                        val score = rank + continuity * 0.35f
                        if (score > chosenScore) {
                            chosenScore = score
                            chosenY = y
                        }
                    }
                }
                val supportedBarColor = barColor(color).takeIf {
                    it != AuctionBarColor.NONE && hasHorizontalBarSupport(
                        pixels, width, height, x, y, it
                    )
                } ?: AuctionBarColor.NONE
                when (supportedBarColor) {
                    AuctionBarColor.RED -> { redRun++; greenRun = 0 }
                    AuctionBarColor.GREEN -> { greenRun++; redRun = 0 }
                    AuctionBarColor.NONE -> {
                        maxRed = max(maxRed, redRun); maxGreen = max(maxGreen, greenRun)
                        redRun = 0; greenRun = 0
                    }
                }
            }
            maxRed = max(maxRed, redRun)
            maxGreen = max(maxGreen, greenRun)
            if (chosenY != null) {
                lineCount++
                previousY = chosenY
                missingCurveColumns = 0
            } else {
                // Do not let one early curve segment permanently suppress the
                // trace after a genuine gap or a large vertical discontinuity.
                // A short gap keeps continuity; three missing columns release it.
                missingCurveColumns++
                if (missingCurveColumns >= 3) previousY = null
            }
            val color = when {
                maxRed >= 3 && maxRed > maxGreen -> AuctionBarColor.RED
                maxGreen >= 3 && maxGreen > maxRed -> AuctionBarColor.GREEN
                else -> AuctionBarColor.NONE
            }
            val run = max(maxRed, maxGreen)
            if (color != AuctionBarColor.NONE) barCount++
            columns += Sample(chosenY?.toFloat()?.div(max(1, height - 1)),
                (run.toFloat() / height).coerceIn(0f, 1f), color)
        }

        val bucket = ceil(width.toDouble() / maximumSamples).toInt().coerceAtLeast(1)
        val samples = columns.chunked(bucket).mapIndexed { index, group ->
            val ys = group.mapNotNull { it.lineY }
            val barHeight = group.maxOfOrNull { it.height } ?: 0f
            val strongestColors = group.asSequence()
                .filter { it.height == barHeight && it.color != AuctionBarColor.NONE }
                .map { it.color }
                .distinct()
                .toList()
            val barColor = strongestColors.singleOrNull() ?: AuctionBarColor.NONE
            AuctionChartSample(
                x = ((index * bucket + group.size / 2f) / width).coerceIn(0f, 1f),
                lineY = if (ys.isEmpty()) null else ys.average().toFloat(),
                barHeight = barHeight,
                barColor = barColor
            )
        }
        val lineCoverage = lineCount.toFloat() / width
        val barCoverage = barCount.toFloat() / width
        // Global coverage alone can hide a long blank interval when the rest
        // of the curve is dense. Measure gaps after downsampling as well, so
        // the warning reflects a visibly broken trace rather than only its
        // total number of detected pixels.
        var longestMissingSampleRun = 0
        var currentMissingSampleRun = 0
        for (sample in samples) {
            if (sample.lineY == null) {
                currentMissingSampleRun++
                longestMissingSampleRun = max(longestMissingSampleRun, currentMissingSampleRun)
            } else {
                currentMissingSampleRun = 0
            }
        }
        val longestGapRatio = longestMissingSampleRun.toFloat() / samples.size.coerceAtLeast(1)
        val warnings = buildList {
            if (lineCoverage < 0.15f) add("竞价曲线像素覆盖不足，无法可靠还原完整曲线")
            if (barCoverage < 0.01f) add("未检测到连续红绿柱，可能是截图未包含柱状区域或颜色主题不匹配")
            if (lineCoverage in 0.15f..<0.5f) add("竞价曲线存在较多缺失采样点")
            if (longestGapRatio >= 0.05f) add("竞价曲线存在连续缺失区段，不能视为完整曲线")
        }
        return AuctionChartTrace(region, width, height, samples, lineCoverage, barCoverage, warnings)
    }

    private fun hasHorizontalSupport(
        pixels: IntArray, width: Int, height: Int, x: Int, y: Int, background: Float
    ): Boolean {
        val top = max(0, y - 2)
        val bottom = min(height - 1, y + 2)
        val leftX = x - 1
        if (leftX >= 0) {
            for (neighborY in top..bottom) {
                if (lineRank(pixels[neighborY * width + leftX], background) > 0) return true
            }
        }
        val rightX = x + 1
        if (rightX < width) {
            for (neighborY in top..bottom) {
                if (lineRank(pixels[neighborY * width + rightX], background) > 0) return true
            }
        }
        return false
    }

    private fun hasHorizontalBarSupport(
        pixels: IntArray, width: Int, height: Int, x: Int, y: Int, expected: AuctionBarColor
    ): Boolean {
        val top = max(0, y - 2)
        val bottom = min(height - 1, y + 2)
        val leftX = x - 1
        if (leftX >= 0) {
            for (neighborY in top..bottom) {
                if (barColor(pixels[neighborY * width + leftX]) == expected) return true
            }
        }
        val rightX = x + 1
        if (rightX < width) {
            for (neighborY in top..bottom) {
                if (barColor(pixels[neighborY * width + rightX]) == expected) return true
            }
        }
        return false
    }

    private fun lineRank(color: Int, background: Float): Int {
        val r = color shr 16 and 0xff
        val g = color shr 8 and 0xff
        val b = color and 0xff
        val high = max(r, max(g, b))
        val low = min(r, min(g, b))
        if (high == 0) return 0
        val saturation = (high - low).toFloat() / high
        val hue = hue(r, g, b, high, high - low)
        if (saturation > 0.35f && hue in 18f..78f) return 4
        if (saturation > 0.35f && hue in 175f..265f) return 3
        val luminance = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
        return if (background < 0.55f && saturation < 0.16f && luminance > 0.78f) 1 else 0
    }

    private fun barColor(color: Int): AuctionBarColor {
        val r = color shr 16 and 0xff
        val g = color shr 8 and 0xff
        val b = color and 0xff
        return when {
            r >= 105 && r > g * 1.25f && r > b * 1.2f -> AuctionBarColor.RED
            g >= 95 && g > r * 1.2f && g > b * 1.05f -> AuctionBarColor.GREEN
            else -> AuctionBarColor.NONE
        }
    }

    private fun borderLuma(pixels: IntArray, width: Int, height: Int): Float {
        var sum = 0.0
        var count = 0
        for (x in 0 until width) {
            sum += luma(pixels[x]); sum += luma(pixels[(height - 1) * width + x]); count += 2
        }
        for (y in 1 until height - 1) {
            sum += luma(pixels[y * width]); sum += luma(pixels[y * width + width - 1]); count += 2
        }
        return (sum / count.coerceAtLeast(1)).toFloat()
    }

    private fun luma(color: Int): Double {
        val r = color shr 16 and 0xff; val g = color shr 8 and 0xff; val b = color and 0xff
        return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
    }

    private fun hue(r: Int, g: Int, b: Int, high: Int, delta: Int): Float {
        if (delta == 0) return 0f
        val h = when (high) {
            r -> 60f * (g - b).toFloat() / delta
            g -> 60f * ((b - r).toFloat() / delta + 2f)
            else -> 60f * ((r - g).toFloat() / delta + 4f)
        }
        return (h + 360f) % 360f
    }

    private data class Sample(val lineY: Float?, val height: Float, val color: AuctionBarColor)
}
