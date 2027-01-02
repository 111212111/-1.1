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

    @Test fun doesNotJumpToAnUnrelatedColoredObjectAcrossACurveGap() {
        val w = 80; val h = 40
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        for (x in 0 until w) {
            if (x !in 20..25) pixels[10 * w + x] = 0xffffff00.toInt()
        }
        // A disconnected yellow UI mark must not be mistaken for the curve.
        pixels[30 * w + 20] = 0xffffff00.toInt()
        pixels[30 * w + 21] = 0xffffff00.toInt()
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        val gapSamples = trace.samples.filter { it.x in 0.25f..0.30f }
        assertTrue(gapSamples.isNotEmpty())
        assertTrue(gapSamples.all { it.lineY == null })
    }


    @Test fun resumesCurveTrackingAfterLongGapAtNewVerticalLevel() {
        val w = 100; val h = 50
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        for (x in 0 until 40) pixels[10 * w + x] = 0xffffff00.toInt()
        // A real chart trace resumes after a blank span at a new y coordinate.
        for (x in 48 until w) pixels[32 * w + x] = 0xffffff00.toInt()
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        val resumed = trace.samples.filter { it.x > 0.5f }
        assertTrue(resumed.isNotEmpty())
        assertTrue(resumed.any { (it.lineY ?: 0f) > 0.6f })
    }

    @Test fun warnsWhenCurveHasLongContinuousMissingSegmentEvenWithHighOverallCoverage() {
        val w = 120; val h = 50
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        // The trace is present over most of the chart, but a sustained blank
        // interval must still be reported as incomplete.
        for (x in 0 until 42) pixels[10 * w + x] = 0xffffff00.toInt()
        for (x in 66 until w) pixels[28 * w + x] = 0xffffff00.toInt()
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        assertTrue(trace.lineCoverage > 0.7f)
        assertTrue(trace.warnings.any { it.contains("连续缺失区段") })
    }

    @Test fun detectsRedAndGreenVerticalBars() {
        val w = 40; val h = 30
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        for (y in 10 until 25) {
            pixels[y * w + 8] = 0xffff2020.toInt()
            pixels[y * w + 9] = 0xffff2020.toInt()
        }
        for (y in 5 until 25) {
            pixels[y * w + 24] = 0xff20dd20.toInt()
            pixels[y * w + 25] = 0xff20dd20.toInt()
        }
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        assertTrue(trace.barCoverage > 0f)
        val red = trace.samples.first { it.barColor == AuctionBarColor.RED }
        val green = trace.samples.first { it.barColor == AuctionBarColor.GREEN }
        assertTrue(red.barHeight > 0.4f)
        assertTrue(green.barHeight > red.barHeight)
    }

    @Test fun marksEqualHeightMixedColorBarsAsAmbiguousWithinSampleBucket() {
        val w = 40; val h = 30
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        // The SDK enforces at least 16 samples; with width 40 this creates
        // three-column buckets. Put equal-height red and green bars in bucket 2.
        for (y in 8 until 24) {
            pixels[y * w + 6] = 0xffff2020.toInt()
            pixels[y * w + 7] = 0xffff2020.toInt()
            pixels[y * w + 8] = 0xff20dd20.toInt()
            pixels[y * w + 9] = 0xff20dd20.toInt()
        }
        val trace = AuctionChartAnalyzer(16).analyzePixels(pixels, w, h, region)
        val mixedBucket = trace.samples.first { it.x in 0.15f..0.25f }
        assertTrue(mixedBucket.barHeight > 0.4f)
        assertEquals(AuctionBarColor.NONE, mixedBucket.barColor)
    }

    @Test fun ignoresShortIsolatedRedGreenUiMarks() {
        val w = 40; val h = 30
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        // Two-pixel colored marks can come from labels or small UI icons,
        // but are too short to be treated as auction volume bars.
        pixels[8 * w + 8] = 0xffff2020.toInt()
        pixels[9 * w + 8] = 0xffff2020.toInt()
        pixels[12 * w + 24] = 0xff20dd20.toInt()
        pixels[13 * w + 24] = 0xff20dd20.toInt()
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        assertEquals(0f, trace.barCoverage, 0f)
        assertTrue(trace.samples.all { it.barColor == AuctionBarColor.NONE })
    }

    @Test fun ignoresIsolatedTallRedGreenUiLines() {
        val w = 40; val h = 30
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        // Tall but one-pixel-wide UI separators should not count as volume bars.
        for (y in 5 until 27) pixels[y * w + 8] = 0xffff2020.toInt()
        for (y in 3 until 25) pixels[y * w + 24] = 0xff20dd20.toInt()
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        assertEquals(0f, trace.barCoverage, 0f)
        assertTrue(trace.samples.all { it.barColor == AuctionBarColor.NONE })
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


    @Test fun scansCurveAndBarsAtChartEdgesWithoutNeighborOverflow() {
        val w = 40; val h = 30
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        for (x in 0 until w) pixels[4 * w + x] = 0xffffff00.toInt()
        for (y in 8 until 25) {
            pixels[y * w] = 0xffff2020.toInt()
            pixels[y * w + 1] = 0xffff2020.toInt()
            pixels[y * w + (w - 1)] = 0xff20dd20.toInt()
            pixels[y * w + (w - 2)] = 0xff20dd20.toInt()
        }
        val trace = analyzer.analyzePixels(pixels, w, h, region)
        assertTrue(trace.lineCoverage > 0.9f)
        assertTrue(trace.barCoverage > 0f)
        assertTrue(trace.samples.any { it.barColor == AuctionBarColor.RED })
        assertTrue(trace.samples.any { it.barColor == AuctionBarColor.GREEN })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidChartRegion() { NormalizedRect(0.8f, 0f, 0.2f, 1f) }
}
