package com.example.stockocr

internal class StockRegionLocator {
    fun locate(detection: TextDetection, imageWidth: Int, imageHeight: Int): OcrRegion {
        val x = detection.centerX / imageWidth
        val y = detection.centerY / imageHeight
        val text = detection.text.replace(" ", "")

        return when {
            y < 0.13f -> OcrRegion.HEADER
            listOf("买一", "买二", "买三", "卖一", "卖二", "卖三", "委比")
                .any(text::contains) -> OcrRegion.ORDER_BOOK
            x > 0.52f && y > 0.16f -> OcrRegion.QUOTE_PANEL
            x < 0.52f && y > 0.2f && y < 0.88f -> OcrRegion.CHART
            else -> OcrRegion.OTHER
        }
    }

    fun label(
        detections: List<TextDetection>,
        imageWidth: Int,
        imageHeight: Int
    ): List<TextDetection> = detections.map {
        it.copy(region = locate(it, imageWidth, imageHeight))
    }
}
