package com.example.stockocr

/**
 * Confidence for stock-field extraction, deliberately excluding unrelated UI,
 * chart-axis labels and decorative OCR detections.
 *
 * Only labelled quote evidence and its immediately adjacent numeric value,
 * plus stock identity evidence in the header, contribute to text confidence.
 */
internal class StockOcrConfidence {
    fun score(
        detections: List<TextDetection>,
        fields: StockFields,
        imageWidth: Int,
        imageHeight: Int
    ): Float {
        if (detections.isEmpty() || imageWidth <= 0 || imageHeight <= 0) return 0f

        val labels = listOf(
            "现价", "最新价", "涨跌幅", "涨幅", "今开", "开盘", "最高", "最高价",
            "最低", "最低价", "昨收", "前收", "成交量", "成交额", "量比",
            "换手率", "流通市值", "买一", "买1", "卖一", "卖1"
        )
        val evidence = linkedSetOf<Int>()
        val normalized = detections.map { it.text.replace(" ", "").replace("：", ":") }

        detections.forEachIndexed { index, item ->
            val text = normalized[index]
            if (labels.any(text::contains)) evidence += index

            // Header identity is useful evidence; generic navigation text is not.
            if (item.centerY <= imageHeight * 0.12f &&
                ((fields.stockCode != null && text.contains(fields.stockCode)) ||
                    (fields.stockName != null && text.contains(fields.stockName)))
            ) {
                evidence += index
            }
        }

        // Pair labelled fields with the closest numeric box to their right.
        detections.forEachIndexed { labelIndex, labelBox ->
            if (labels.none(normalized[labelIndex]::contains)) return@forEachIndexed
            val maxVerticalGap = maxOf(
                labelBox.bottom - labelBox.top,
                (imageHeight * 0.012f).toInt()
            ).toFloat() * 1.5f
            val maxHorizontalGap = maxOf(
                (labelBox.right - labelBox.left) * 5,
                (imageWidth * 0.18f).toInt()
            )
            val candidate = detections.indices
                .filter { valueIndex ->
                    if (valueIndex == labelIndex) return@filter false
                    val value = detections[valueIndex]
                    value.left >= labelBox.right &&
                        value.left - labelBox.right <= maxHorizontalGap &&
                        kotlin.math.abs(value.centerY - labelBox.centerY) <= maxVerticalGap &&
                        Regex("[-+]?\\d+(?:[,.]\\d+)?%?").containsMatchIn(normalized[valueIndex])
                }
                .minByOrNull { valueIndex ->
                    val value = detections[valueIndex]
                    kotlin.math.abs(value.centerY - labelBox.centerY) * 4f +
                        (value.left - labelBox.right).toFloat()
                }
            if (candidate != null) evidence += candidate
        }

        val evidenceConfidence = evidence.map { detections[it].confidence.coerceIn(0f, 1f) }
            .average().takeIf { it.isFinite() }?.toFloat() ?: 0f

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
        return (evidenceConfidence * 0.7f + fieldCoverage * 0.3f).coerceIn(0f, 1f)
    }
}
