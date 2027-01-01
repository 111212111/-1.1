package com.example.stockocr

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal data class DetectorTensorSize(val width: Int, val height: Int)
internal data class RecognitionTensorSize(
    val inputWidth: Int,
    val resizedWidth: Int,
    val height: Int
)

/**
 * Mirrors the PP-OCRv6 inference resize rules recorded in each model's inference.yml.
 */
internal object PpOcrInputGeometry {
    fun detector(
        sourceWidth: Int,
        sourceHeight: Int,
        limitSideLength: Int = 736,
        maxSideLimit: Int = 4000
    ): DetectorTensorSize {
        require(sourceWidth > 0 && sourceHeight > 0)
        require(limitSideLength > 0 && maxSideLimit >= 32)

        var ratio = 1.0
        val shortSide = min(sourceWidth, sourceHeight)
        if (shortSide < limitSideLength) {
            ratio = limitSideLength.toDouble() / shortSide
        }

        var resizedWidth = (sourceWidth * ratio).toInt()
        var resizedHeight = (sourceHeight * ratio).toInt()
        if (max(resizedWidth, resizedHeight) > maxSideLimit) {
            ratio = maxSideLimit.toDouble() / max(resizedWidth, resizedHeight)
            resizedWidth = (resizedWidth * ratio).toInt()
            resizedHeight = (resizedHeight * ratio).toInt()
        }

        val width = max((resizedWidth / 32.0).roundToInt() * 32, 32)
        val height = max((resizedHeight / 32.0).roundToInt() * 32, 32)
        return DetectorTensorSize(width, height)
    }

    fun recognition(
        sourceWidth: Int,
        sourceHeight: Int,
        imageHeight: Int = 48,
        baseWidth: Int = 320
    ): RecognitionTensorSize {
        require(sourceWidth > 0 && sourceHeight > 0)
        require(imageHeight > 0 && baseWidth > 0)

        val ratio = sourceWidth.toDouble() / sourceHeight
        val scaledWidth = ceil(imageHeight * ratio).toInt()
        val inputWidth = max(baseWidth, (imageHeight * max(baseWidth.toDouble() / imageHeight, ratio)).toInt())
        val resizedWidth = min(inputWidth, scaledWidth).coerceAtLeast(1)
        return RecognitionTensorSize(inputWidth, resizedWidth, imageHeight)
    }
}
