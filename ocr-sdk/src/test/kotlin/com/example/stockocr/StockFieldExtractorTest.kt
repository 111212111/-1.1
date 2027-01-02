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
    fun turnoverAmountIsNotMisreadAsTradingVolume() {