package com.example.stockocr

/**
 * Joins screenshots for the phases included in this batch into one stock row.
 * Morning-only and closing-only batches are valid; original per-image results remain in JSON.
 */
internal object StockOcrAggregator {
    fun aggregate(results: List<StockOcrResult>): List<StockOcrStockRecord> {
        if (results.isEmpty()) return emptyList()
        val parent = IntArray(results.size) { it }
        fun root(index: Int): Int {
            var current = index
            while (parent[current] != current) {
                parent[current] = parent[parent[current]]
                current = parent[current]
            }
            return current
        }
        fun union(a: Int, b: Int) {
            val ra = root(a)
            val rb = root(b)
            if (ra != rb) parent[rb] = ra
        }

        val codeByIndex = results.map { result ->
            result.fields.stockCode?.filter(Char::isDigit)?.takeIf { it.length == 6 }
        }
        val firstByCode = mutableMapOf<String, Int>()
        val indexesByName = mutableMapOf<String, MutableList<Int>>()
        results.forEachIndexed { index, result ->
            val code = codeByIndex[index]
            val name = normalizeName(result.fields.stockName)
            if (code != null) firstByCode.putIfAbsent(code, index)?.let { union(index, it) }
            if (name != null) indexesByName.getOrPut(name) { mutableListOf() }.add(index)
        }
        // Stock code is authoritative. Use name fallback only when it does not
        // ambiguously point at multiple different six-digit stock codes.
        indexesByName.values.forEach { indexes ->
            val distinctCodes = indexes.mapNotNull { codeByIndex[it] }.distinct()
            if (distinctCodes.size <= 1) {
                indexes.drop(1).forEach { union(indexes.first(), it) }
            }
        }

        return results.indices.groupBy { root(it) }.values.map { indexes ->
            val images = indexes.map { results[it] }
            val ranked = images.sortedByDescending { it.confidence }
            val best = ranked.first().fields
            val morningFields = morningBest(images)
            val closeFields = closeBest(images)
            val code = ranked.firstNotNullOfOrNull { it.fields.stockCode?.takeIf(String::isNotBlank) }
            val name = ranked.firstNotNullOfOrNull { it.fields.stockName?.takeIf(String::isNotBlank) }
            val morning = images.filter { it.phase == StockImagePhase.MORNING }
            val close = images.filter { it.phase == StockImagePhase.CLOSE }
            val warnings = mutableListOf<String>()
            warnings += images.flatMap { it.warnings }

            // A phase count is meaningful only when this stock has at least one
            // screenshot in that phase. Mixed batches may contain different stocks
            // in the morning and closing runs.
            if (morning.isNotEmpty() && morning.size != 2) {
                warnings += "早盘东方财富截图数量为 ${morning.size} 张，预期 2 张"
            }
            if (close.isNotEmpty() && close.size != 2) {
                warnings += "收盘同花顺截图数量为 ${close.size} 张，预期 2 张"
            }
            val auctionValues = distinctValues(morning.map { it.fields.changePercent })
            val closeValues = distinctValues(close.map { it.fields.changePercent })
            val auctionChange = preferredValue(morning)
            val closeChange = preferredValue(close)

            // Per-image warnings must not contradict the merged stock row.
            // Keep original warnings in each StockOcrResult for image-level review,
            // but suppress missing-field warnings once another image resolved them.
            if (images.any { !it.fields.stockCode.isNullOrBlank() }) {
                warnings.removeAll { it == "未识别到有效的 6 位 A 股代码" }
            }
            if (images.any { !it.fields.changePercent.isNullOrBlank() }) {
                warnings.removeAll { it == "未识别到涨跌幅" }
            }
            if (auctionValues.size > 1) warnings += "早盘竞价涨幅存在冲突，需复核：${auctionValues.joinToString("/")}"
            if (closeValues.size > 1) warnings += "收盘涨幅存在冲突，需复核：${closeValues.joinToString("/")}"
            StockOcrStockRecord(
                stockCode = code,
                stockName = name,
                fields = best.copy(
                    stockCode = code,
                    stockName = name,
                    volumeRatio = morningFields?.volumeRatio ?: best.volumeRatio,
                    auctionAmountWan = morningFields?.auctionAmountWan ?: best.auctionAmountWan,
                    auctionTurnoverRate = morningFields?.auctionTurnoverRate ?: best.auctionTurnoverRate,
                    floatMarketCapYi = morningFields?.floatMarketCapYi ?: best.floatMarketCapYi,
                    bidPrices = morningFields?.bidPrices?.takeIf { it.isNotEmpty() } ?: best.bidPrices,
                    askPrices = morningFields?.askPrices?.takeIf { it.isNotEmpty() } ?: best.askPrices,
                    bidVolumesHands = morningFields?.bidVolumesHands?.takeIf { it.isNotEmpty() } ?: best.bidVolumesHands,
                    askVolumesHands = morningFields?.askVolumesHands?.takeIf { it.isNotEmpty() } ?: best.askVolumesHands,
                    limitUpSealSuccessRate = closeFields?.limitUpSealSuccessRate ?: best.limitUpSealSuccessRate,
                    limitUpCountOneYear = closeFields?.limitUpCountOneYear ?: best.limitUpCountOneYear,
                    nextDayOpenChangePercent = closeFields?.nextDayOpenChangePercent ?: best.nextDayOpenChangePercent,
                    nextDayCloseChangePercent = closeFields?.nextDayCloseChangePercent ?: best.nextDayCloseChangePercent
                ),
                auctionChangePercent = auctionChange,
                closeChangePercent = closeChange,
                morningImageIds = morning.map { it.id },
                closeImageIds = close.map { it.id },
                warnings = warnings.distinct()
            )
        }.sortedBy { it.stockCode ?: it.stockName.orEmpty() }
    }

    private fun morningBest(images: List<StockOcrResult>): StockFields? =
        images.filter { it.phase == StockImagePhase.MORNING }
            .maxByOrNull { it.confidence }?.fields

    private fun closeBest(images: List<StockOcrResult>): StockFields? =
        images.filter { it.phase == StockImagePhase.CLOSE }
            .maxByOrNull { it.confidence }?.fields

    private fun preferredValue(images: List<StockOcrResult>): String? =
        images.sortedByDescending { it.confidence }
            .firstNotNullOfOrNull { it.fields.changePercent?.takeIf(String::isNotBlank) }

    private fun distinctValues(values: List<String?>): List<String> =
        values.filterNotNull().map(String::trim).filter(String::isNotEmpty).distinct()

    private fun normalizeName(value: String?): String? =
        value?.filter(Char::isLetterOrDigit)?.uppercase()?.takeIf(String::isNotBlank)
}
