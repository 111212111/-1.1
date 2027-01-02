package com.example.stockocr

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

/** Pure quality assessment so its decision thresholds can be tested on the JVM. */
internal object StockImageQualityAssessment {
    fun assess(width: Int, height: Int, minLuma: Int, maxLuma: Int, variance: Double): List<String> {
        val warnings = mutableListOf<String>()
        if (width < 480 || height < 320) {
            warnings += "截图分辨率偏低（${width}×${height}），小字体和盘口数字可能漏识别"
        }
        val range = maxLuma - minLuma
        if (range < 5 || variance < 2.0) {
            warnings += "截图画面近乎单色或空白，可能选错图片或截图内容不完整"
        } else if (range < 28 || variance < 45.0) {
            warnings += "截图整体对比度偏低，文字和曲线识别结果需重点复核"
        }
        return warnings
    }
}

/** Conservative input-image checks. Findings are warnings only; inference still runs. */
internal class StockImageQualityAnalyzer(
    private val minimumWidth: Int = 480,
    private val minimumHeight: Int = 320,
    private val sampleColumns: Int = 32,
    private val sampleRows: Int = 32
) {
    init {
        require(minimumWidth > 0 && minimumHeight > 0)
        require(sampleColumns >= 2 && sampleRows >= 2)
    }

    fun inspect(bitmap: Bitmap): List<String> {
        var minLuma = 255
        var maxLuma = 0
        var sum = 0.0
        var squaredSum = 0.0
        val count = sampleColumns * sampleRows
        for (row in 0 until sampleRows) {
            val y = row * (bitmap.height - 1) / (sampleRows - 1)
            for (column in 0 until sampleColumns) {
                val x = column * (bitmap.width - 1) / (sampleColumns - 1)
                val color = bitmap.getPixel(x, y)
                val r = color shr 16 and 0xff
                val g = color shr 8 and 0xff
                val b = color and 0xff
                val luma = (0.2126 * r + 0.7152 * g + 0.0722 * b).toInt().coerceIn(0, 255)
                minLuma = min(minLuma, luma)
                maxLuma = max(maxLuma, luma)
                sum += luma
                squaredSum += luma.toDouble() * luma
            }
        }
        val mean = sum / count
        val variance = (squaredSum / count - mean * mean).coerceAtLeast(0.0)
        val warnings = StockImageQualityAssessment.assess(
            bitmap.width, bitmap.height, minLuma, maxLuma, variance
        ).toMutableList()
        if (minimumWidth != 480 || minimumHeight != 320) {
            // Preserve constructor configurability for callers that tune resolution thresholds.
            if (bitmap.width < minimumWidth || bitmap.height < minimumHeight) {
                warnings.removeAll { it.startsWith("截图分辨率偏低") }
                warnings.add(0, "截图分辨率偏低（${bitmap.width}×${bitmap.height}），小字体和盘口数字可能漏识别")
            } else {
                warnings.removeAll { it.startsWith("截图分辨率偏低") }
            }
        }
        return warnings
    }
}
