package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuctionChartAnalyzerTest {
    private val analyzer = AuctionChartAnalyzer(64)
    private val region = NormalizedRect(0f, 0f, 1f, 1f)

    @Test fun extractsYellowCurveCoordinates() {
        val w = 80; val h = 40
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        for (x in 0 until w) pixels[(8 + x / 4) * w + x] = 0xffffff00.toInt()
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        assertTrue(trace.lineCoverage > 0.95f)
        assertTrue(trace.samples.size in 1..64)
        assertTrue(trace.samples.all { it.lineY != null })
        assertTrue(trace.samples.last().lineY!! > trace.samples.first().lineY!!)
    }

    @Test fun detectsRedAndGreenVerticalBars() {
        val w = 40; val h = 30
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        for (y in 10 until 25) pixels[y * w + 8] = 0xffff2020.toInt()
        for (y in 5 until 25) pixels[y * w + 24] = 0xff20dd20.toInt()
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        assertTrue(trace.barCoverage > 0f)
        val red = trace.samples.first { it.barColor == AuctionBarColor.RED }
        val green = trace.samples.first { it.barColor == AuctionBarColor.GREEN }
        assertTrue(red.barHeight > 0.4f)
        assertTrue(green.barHeight > red.barHeight)
    }

    @Test fun ignoresNeutralGridOnLightBackground() {
        val w = 40; val h = 20
        val pixels = IntArray(w * h) { 0xffffffff.toInt() }
        for (x in 0 until w) pixels[5 * w + x] = 0xffcccccc.toInt()
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        assertEquals(0f, trace.lineCoverage, 0f)
        assertTrue(trace.samples.all { it.lineY == null })
    }

    @Test fun emptyChartReturnsWarningsAndNoInventedTrace() {
        val pixels = IntArray(400) { 0xff202020.toInt() }
        val trace = analyzer.analyzePixels(pixels, 20, 20, region)
        assertEquals(0f, trace.lineCoverage, 0f)
        assertEquals(0f, trace.barCoverage, 0f)
        assertTrue(trace.warnings.isNotEmpty())
        assertTrue(trace.samples.all { it.barColor == AuctionBarColor.NONE && it.lineY == null })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidChartRegion() { NormalizedRect(0.8f, 0f, 0.2f, 1f) }
}
