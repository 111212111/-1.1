package com.example.stockocr

import java.math.BigDecimal
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

internal class StockFieldExtractor {
    fun extract(
        detections: List<TextDetection>,
        width: Int,
        height: Int
    ): Pair<StockFields, List<String>> {
        val lines = groupLines(detections)
        val allText = lines.joinToString("\n") { it.text }
        // Use line-grouped, left-to-right text for the header. Stock codes
        // are sometimes split into adjacent OCR boxes (for example "000" + "721").
        val headerLines = lines.filter { it.y < height * 0.35f }
        val headerText = headerLines.joinToString("") { it.text }
        val warnings = mutableListOf<String>()

        val dateMatch = datePattern.find(allText)
        val tradeDate = dateMatch?.let { match ->
            val raw = "${match.groupValues[1]}-${match.groupValues[2]}-${match.groupValues[3]}"
            val parser = SimpleDateFormat("yyyy-M-d", Locale.ROOT).apply { isLenient = false }
            val position = ParsePosition(0)
            val parsed = parser.parse(raw, position)
            if (parsed != null && position.index == raw.length) {
                SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(parsed)
            } else null
        }
        if (dateMatch != null && tradeDate == null) warnings += "日期格式无效，未填入日期字段"
        val boardMatch = boardHeightPattern.find(headerText)
        val boardHeight = boardMatch?.groupValues?.get(1)
            ?: if (headerText.contains("首板") && !headerText.contains("非首板")) "1" else null
        val isFirstBoard = when {
            headerText.contains("非首板") -> "否"
            headerText.contains("首板") -> "是"
            boardHeight != null -> if (boardHeight == "1") "是" else "否"
            else -> null
        }

        // Mainland A-share numeric prefixes are 0, 3, or 6. Search the
        // joined header line as well as individual boxes to recover split codes.
        val codePattern = Regex("(?<!\\d)([034689]\\d{5})(?!\\d)")
        val code = codePattern.find(headerText)?.groupValues?.get(1)
            ?: detections.asSequence()
                .filter { it.centerY < height * 0.35f }
                .mapNotNull { codePattern.find(it.text)?.groupValues?.get(1) }
                .firstOrNull()
        if (code == null) warnings += "未识别到有效的 6 位 A 股代码"

        val name = detections.asSequence()
            .filter { it.centerY < height * 0.35f }
            .flatMap { item -> Regex("[\\p{IsHan}]{2,6}").findAll(item.text).map { it.value } }
            .firstOrNull { it !in labels && it !in uiTerms }

        val price = valueNearLabel(lines, listOf("现价", "最新价", "最新"))
            ?: firstNumericInRightColumn(lines, width, height)
        val change = percentNearLabel(lines, listOf("涨跌幅", "涨幅", "涨跌"))
        val open = valueNearLabel(lines, listOf("今开", "开盘"))
        val high = valueNearLabel(lines, listOf("最高", "最高价"))
        val low = valueNearLabel(lines, listOf("最低", "最低价"))
        val previousClose = valueNearLabel(lines, listOf("昨收", "前收"))
        val volume = quantityNearLabel(lines, listOf("成交量", "总手", "成交"), shareUnits = true)
        val turnover = quantityNearLabel(lines, listOf("成交额", "金额"), shareUnits = false)
        val bid = sidePrices(lines, listOf("买一", "买1", "买2", "买二", "买3", "买三", "买4", "买四", "买5", "买五"))
        val ask = sidePrices(lines, listOf("卖一", "卖1", "卖2", "卖二", "卖3", "卖三", "卖4", "卖四", "卖5", "卖五"))
        val bidVolumes = sideVolumesHands(lines, listOf("买一", "买1", "买2", "买二", "买3", "买三", "买4", "买四", "买5", "买五"))
        val askVolumes = sideVolumesHands(lines, listOf("卖一", "卖1", "卖2", "卖二", "卖3", "卖三", "卖4", "卖四", "卖5", "卖五"))
        val auctionTime = Regex("(?:09:2[0-9]|09:30)(?::[0-5]\\d)?")
            .find(allText)?.value
        val volumeRatio = valueNearLabel(lines, listOf("量比"))
        val auctionAmount = quantityTextNearLabel(
            lines, listOf("集合竞价金额", "竞价金额", "竞价额")
        )?.let(::toWanIfUnitKnown)
        val auctionTurnoverRate = percentNearLabel(lines, listOf("竞价换手率", "换手率"))
        val floatMarketCap = quantityTextNearLabel(
            lines, listOf("流通市值")
        )?.let(::toYiIfUnitKnown)
        val sealSuccess = percentNearLabel(lines, listOf("封板成功率", "涨停成功率"))
        val limitUpCount = valueNearLabel(lines, listOf("近一年涨停次数", "一年涨停次数"))
        val nextOpen = percentNearLabel(lines, listOf("次日开盘", "涨停次日开盘"))
        val nextClose = percentNearLabel(lines, listOf("次日收盘", "涨停次日收盘"))

        if (price == null) warnings += "未识别到最新价"
        if (change == null) warnings += "未识别到涨跌幅"
        if (bid.isEmpty() && ask.isEmpty()) warnings += "未识别到盘口买卖档位"
        if (high != null && low != null && BigDecimal(high) < BigDecimal(low)) {
            warnings += "最高价低于最低价，字段可能识别错误"
        }
        if (price != null && high != null && BigDecimal(price) > BigDecimal(high)) {
            warnings += "最新价高于最高价，字段可能识别错误"
        }
        if (price != null && low != null && BigDecimal(price) < BigDecimal(low)) {
            warnings += "最新价低于最低价，字段可能识别错误"
        }
        return StockFields(
            stockCode = code,
            stockName = name,
            lastPrice = price,
            changePercent = change,
            openPrice = open,
            highPrice = high,
            lowPrice = low,
            previousClose = previousClose,
            volume = volume,
            turnover = turnover,
            bidPrices = bid,
            askPrices = ask,
            auctionTime = auctionTime,
            volumeRatio = volumeRatio,
            auctionAmountWan = auctionAmount,
            auctionTurnoverRate = auctionTurnoverRate,
            floatMarketCapYi = floatMarketCap,
            limitUpSealSuccessRate = sealSuccess,
            limitUpCountOneYear = limitUpCount,
            nextDayOpenChangePercent = nextOpen,
            nextDayCloseChangePercent = nextClose,
            tradeDate = tradeDate,
            isFirstBoard = isFirstBoard,
            boardHeight = boardHeight,
            bidVolumesHands = bidVolumes,
            askVolumesHands = askVolumes
        ) to warnings
    }

    private data class OcrLine(val text: String, val y: Float, val items: List<TextDetection>)

    private fun groupLines(items: List<TextDetection>): List<OcrLine> {
        val groups = mutableListOf<MutableList<TextDetection>>()
        items.sortedBy { it.centerY }.forEach { item ->
            val group = groups.lastOrNull()
            val averageY = group?.map { it.centerY }?.average()?.toFloat()
            if (group != null && averageY != null &&
                abs(item.centerY - averageY) <= maxOf(12f, (item.bottom - item.top) * 0.65f)
            ) {
                group += item
            } else {
                groups += mutableListOf(item)
            }
        }
        return groups.map { group ->
            val sorted = group.sortedBy { it.left }
            OcrLine(sorted.joinToString("") { it.text }, sorted.map { it.centerY }.average().toFloat(), sorted)
        }
    }

    private fun valueNearLabel(lines: List<OcrLine>, labels: List<String>): String? {
        for (line in lines) {
            val text = normalize(line.text)
            val label = labels.firstOrNull { text.contains(it) } ?: continue
            val after = text.substringAfter(label)
            number.find(after)?.value?.let { return normalizeNumber(it) }
            val labelDetection = line.items.firstOrNull { item -> labels.any { normalize(item.text).contains(it) } }
            if (labelDetection != null) {
                line.items.filter { it.left >= labelDetection.right }
                    .sortedBy { it.left }
                    .firstNotNullOfOrNull { number.find(normalize(it.text))?.value }
                    ?.let { return normalizeNumber(it) }
            }
        }
        return null
    }

    private fun percentNearLabel(lines: List<OcrLine>, labels: List<String>): String? {
        val allItems = lines.flatMap { it.items }
        for (line in lines) {
            val text = normalize(line.text)
            // A row can contain several percentages. Only accept the first
            // numeric token after the requested label, and reject it if another
            // known field label occurs first. Some OCR engines omit the % glyph;
            // the explicit field label still establishes the unit.
            val label = labels.sortedByDescending { it.length }
                .firstOrNull(text::contains)
            if (label != null) {
                val remainder = text.substringAfter(label)
                val match = percentValue.find(remainder)
                if (match != null) {
                    val prefix = remainder.substring(0, match.range.first)
                    if (percentageNeighborLabels.none(prefix::contains)) {
                        return normalizePercent(match.value.replace(" ", "").let {
                            if (it.endsWith("%")) it else "$it%"
                        })
                    }
                }
            }
        }

        // OCR boxes for a label and its value can be placed on adjacent text
        // rows when their baselines differ slightly. Recover only a value
        // immediately to the right and within a bounded vertical distance;
        // never borrow across another percentage-field label.
        for (labelItem in allItems) {
            val label = labels.sortedByDescending { it.length }
                .firstOrNull { normalize(labelItem.text).contains(it) } ?: continue
            val maxVerticalGap = maxOf(14f, (labelItem.bottom - labelItem.top) * 0.75f)
            val candidates = allItems.mapNotNull { item ->
                if (item.left < labelItem.right ||
                    abs(item.centerY - labelItem.centerY) > maxVerticalGap
                ) return@mapNotNull null
                val match = percentValue.find(normalize(item.text)) ?: return@mapNotNull null
                Triple(item, match.value, abs(item.centerY - labelItem.centerY))
            }.sortedWith(compareBy<Triple<TextDetection, String, Float>> { it.third }
                .thenBy { it.first.left })
            for ((candidate, value, _) in candidates) {
                val interveningLabel = allItems.any { item ->
                    item !== labelItem &&
                        item.left >= labelItem.right && item.right <= candidate.left &&
                        abs(item.centerY - labelItem.centerY) <= maxVerticalGap &&
                        percentageNeighborLabels.any { normalize(item.text).contains(it) }
                }
                if (!interveningLabel) {
                    return normalizePercent(value.replace(" ", "").let {
                        if (it.endsWith("%")) it else "$it%"
                    })
                }
            }
        }
        return null
    }

    private fun quantityNearLabel(
        lines: List<OcrLine>,
        labels: List<String>,
        shareUnits: Boolean
    ): String? {
        for (line in lines) {
            val text = normalize(line.text)
            // "成交" is a volume shorthand, but it must never consume the
            // amount label "成交额" as if the amount were a share count.
            val label = labels.sortedByDescending { it.length }.firstOrNull {
                text.contains(it) && !(it == "成交" && text.contains("成交额"))
            } ?: continue
            val value = quantity.find(text.substringAfter(label))?.value ?: continue
            return normalizeQuantity(value, shareUnits)
        }
        return null
    }

    private fun firstNumericInRightColumn(lines: List<OcrLine>, width: Int, height: Int): String? =
        lines.asSequence()
            .filter { it.y in (height * 0.08f)..(height * 0.82f) }
            .flatMap { it.items.asSequence() }
            .filter { it.centerX > width * 0.55f }
            .mapNotNull { number.find(normalize(it.text))?.value }
            .firstOrNull()?.let(::normalizeNumber)

    private fun sidePrices(lines: List<OcrLine>, labels: List<String>): List<String?> =
        lines.filter { line ->
            val text = normalize(line.text)
            labels.any(text::contains)
        }.take(5).map { line ->
            val normalizedLine = normalize(line.text)
            val label = labels.sortedByDescending { it.length }
                .firstOrNull(normalizedLine::contains) ?: return@map null
            val labelDetection = line.items.firstOrNull { normalize(it.text).contains(label) }
            val inlineSource = normalize(labelDetection?.text ?: line.text)
            val inlineValue = number.find(inlineSource.substringAfter(label))?.value
            val value = inlineValue ?: labelDetection?.let { labelBox ->
                line.items.asSequence()
                    .filter { it.left >= labelBox.right }
                    .sortedBy { it.left }
                    .mapNotNull { number.find(normalize(it.text))?.value }
                    .firstOrNull()
            }
            value?.let(::normalizeNumber)
        }

    /**
     * Extract the size paired with each labelled order-book row. Keep null
     * placeholders so a missing first level cannot shift level two into level one.
     */
    private fun sideVolumesHands(lines: List<OcrLine>, labels: List<String>): List<String?> =
        lines.filter { line ->
            val text = normalize(line.text)
            labels.any(text::contains)
        }.take(5).map { line ->
            val text = normalize(line.text)
            val label = labels.sortedByDescending { it.length }
                .firstOrNull(text::contains) ?: return@map null
            val labelItem = line.items.firstOrNull { normalize(it.text).contains(label) }
            val tokens = if (labelItem != null) {
                val inline = normalize(labelItem.text).substringAfter(label)
                val inlineTokens = quantity.findAll(inline).map { it.value }.toList()
                if (inlineTokens.size >= 2) inlineTokens else {
                    line.items.asSequence()
                        .filter { it.left >= labelItem.right }
                        .sortedBy { it.left }
                        .mapNotNull { item -> quantity.find(normalize(item.text))?.value }
                        .toList()
                }
            } else {
                quantity.findAll(text.substringAfter(label)).map { it.value }.toList()
            }
            val sizeToken = tokens.getOrNull(1) ?: return@map null
            val numeric = number.find(sizeToken)?.value ?: return@map null
            normalizeNumber(numeric)
        }

    private fun quantityTextNearLabel(lines: List<OcrLine>, labels: List<String>): String? {
        for (line in lines) {
            val text = normalize(line.text)
            val label = labels.sortedByDescending { it.length }.firstOrNull(text::contains) ?: continue
            quantity.find(text.substringAfter(label))?.value?.let { return it }
            val labelDetection = line.items.firstOrNull { item ->
                labels.any { normalize(item.text).contains(it) }
            }
            if (labelDetection != null) {
                line.items.asSequence()
                    .filter { it.left >= labelDetection.right }
                    .sortedBy { it.left }
                    .mapNotNull { quantity.find(normalize(it.text))?.value }
                    .firstOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun toWanIfUnitKnown(value: String): String {
        val normalized = normalize(value)
        val amount = quantity.find(normalized)?.value ?: return value
        val suffix = amount.dropWhile { it.isDigit() || it == ',' || it == '.' || it == '+' || it == '-' }
        val numberValue = amount.takeWhile { it.isDigit() || it == ',' || it == '.' || it == '+' || it == '-' }
        val number = BigDecimal(numberValue.replace(",", ""))
        return when (suffix) {
            "亿", "亿元" -> number.multiply(BigDecimal("10000")).stripTrailingZeros().toPlainString()
            "元" -> number.divide(BigDecimal("10000")).stripTrailingZeros().toPlainString()
            "万", "万元" -> number.stripTrailingZeros().toPlainString()
            else -> number.stripTrailingZeros().toPlainString()
        }
    }

    private fun toYiIfUnitKnown(value: String): String {
        val normalized = normalize(value)
        val amount = quantity.find(normalized)?.value ?: return value
        val suffix = amount.dropWhile { it.isDigit() || it == ',' || it == '.' || it == '+' || it == '-' }
        val numberValue = amount.takeWhile { it.isDigit() || it == ',' || it == '.' || it == '+' || it == '-' }
        val number = BigDecimal(numberValue.replace(",", ""))
        return when (suffix) {
            "万", "万元" -> number.divide(BigDecimal("10000")).stripTrailingZeros().toPlainString()
            "元" -> number.divide(BigDecimal("100000000")).stripTrailingZeros().toPlainString()
            "亿", "亿元" -> number.stripTrailingZeros().toPlainString()
            else -> number.stripTrailingZeros().toPlainString()
        }
    }

    private fun normalize(text: String): String = text
        .replace('：', ':')
        .replace('，', ',')
        .replace('％', '%')
        .replace('﹣', '-')
        .replace('－', '-')
        .lowercase(Locale.ROOT)

    private fun normalizeNumber(value: String): String = runCatching {
        BigDecimal(value.replace(",", "")).stripTrailingZeros().toPlainString()
    }.getOrDefault(value)

    private fun normalizePercent(value: String): String =
        normalizeNumber(value.removeSuffix("%")) + "%"

    private fun normalizeQuantity(value: String, shareUnits: Boolean): String {
        // Keep the raw match for suffix extraction. Removing commas first and
        // then calling removePrefix("1234") on "1,234手" loses the unit.
        val rawNumber = number.find(value)?.value ?: return value
        val numberValue = rawNumber.replace(",", "")
        val suffix = value.removePrefix(rawNumber).trim()
        val multiplier = when (suffix) {
            "亿", "亿元" -> BigDecimal("100000000")
            "万", "万元" -> BigDecimal("10000")
            "手" -> if (shareUnits) BigDecimal("100") else BigDecimal.ONE
            "万手" -> if (shareUnits) BigDecimal("1000000") else BigDecimal("10000")
            "亿手" -> if (shareUnits) BigDecimal("10000000000") else BigDecimal("100000000")
            else -> BigDecimal.ONE
        }
        return BigDecimal(numberValue).multiply(multiplier).stripTrailingZeros().toPlainString()
    }

    companion object {
        private val number = Regex("[-+]?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?")
        private val quantity = Regex("[-+]?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?(?:亿手|万手|亿元|万元|亿|万|手|股|元)?")
        private val percentValue = Regex("[-+]?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?\\s*%?")
        private val percentageNeighborLabels = listOf(
            "涨跌幅", "涨幅", "涨跌", "换手率", "振幅", "量比",
            "封板成功率", "涨停成功率", "次日开盘", "次日收盘"
        )
        private val datePattern = Regex("(20\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})(?:日)?")
        private val boardHeightPattern = Regex("(?<!\\d)(\\d{1,2})\\s*连板")
        private val labels = setOf(
            "现价", "最新", "涨跌幅", "涨幅", "今开", "开盘", "最高", "最低",
            "昨收", "前收", "成交", "成交量", "成交额", "买一", "买1", "卖一", "卖1", "盘口"
        )
        private val uiTerms = setOf(
            "集合竞价", "集合", "竞价", "分时", "盘口", "买卖", "买入", "卖出",
            "五档", "明细", "自选", "自选股", "行情", "交易", "市场", "A股"
        )
    }
}
