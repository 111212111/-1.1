    @Test
    fun expandsThousandsSeparatorsBeforeApplyingShareUnits() {
        val items = listOf(
            detection("成交量", 300, 100),
            detection("1,234手", 390, 100)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals("123400", fields.volume)
    }

    @Test
    fun expandsThousandsSeparatorsWithTenThousandShareUnits() {
        val items = listOf(
            detection("成交量", 300, 100),
            detection("1,234万手", 390, 100)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals("1234000000", fields.volume)
    }

    @Test
    fun doesNotTreatNumericOrderBookLabelsAsPrices() {
        val items = listOf(
            detection("买1", 300, 100), detection("10.48", 380, 100),
            detection("卖1", 300, 130), detection("10.52", 380, 130)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals(listOf("10.48"), fields.bidPrices)
        assertEquals(listOf("10.52"), fields.askPrices)
    }

    @Test
    fun extractsPriceWhenOrderBookLabelAndPriceShareOneOcrBox() {
        val items = listOf(
            detection("买1 10.48", 300, 100),
            detection("卖1 10.52", 300, 130)
        )
        val (fields, _) = extractor.extract(items, 500, 300)
        assertEquals(listOf("10.48"), fields.bidPrices)
        assertEquals(listOf("10.52"), fields.askPrices)
    }

    @Test
    fun turnoverAmountIsNotMisreadAsTradingVolume() {