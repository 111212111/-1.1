package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StockFieldCatalogTest {
    @Test
    fun exposesAllThirtySixFieldsInStableColumnOrder() {
        val fields = StockFieldCatalog.all

        assertEquals(36, fields.size)
        assertEquals((1..36).toList(), fields.map { it.index })
        assertEquals("日期", fields.first().name)
        assertEquals("备注", fields.last().name)
        assertEquals(36, fields.map { it.key }.distinct().size)
    }

    @Test
    fun keepsRuleJudgmentsOutsideTheOcrModule() {
        val engineOwned = StockFieldCatalog.all.filter {
            it.handling == StockFieldHandling.ENGINE_REQUIRED
        }

        assertTrue(engineOwned.any { it.key == "officialPattern" })
        assertTrue(engineOwned.any { it.key == "conditionOneResult" })
        assertTrue(engineOwned.any { it.key == "fakeOrderJudgment" })
        assertEquals(StockFieldHandling.USER_INPUT,
            StockFieldCatalog.all.single { it.key == "auctionToPreviousDayRatio" }.handling)
        assertEquals(StockFieldHandling.POST_CLOSE,
            StockFieldCatalog.all.single { it.key == "closeChangePercent" }.handling)
    }
}
