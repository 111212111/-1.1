package com.example.stockocr

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class StockImageQualityAnalyzerTest {
    private val analyzer = StockImageQualityAnalyzer()

    @Test fun warnsWhenScreenshotResolutionIsTooSmall() {
        val bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888)
        try {
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                bitmap.setPixel(x, y, if ((x / 12 + y / 12) % 2 == 0) Color.BLACK else Color.WHITE)
            }
            assertTrue(analyzer.inspect(bitmap).any { it.contains("分辨率偏低") })
        } finally { bitmap.recycle() }
    }

    @Test fun warnsWhenScreenshotIsNearlyBlank() {
        val bitmap = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.rgb(18, 18, 18))
            assertTrue(analyzer.inspect(bitmap).any { it.contains("近乎单色或空白") })
        } finally { bitmap.recycle() }
    }

    @Test fun acceptsReadableHighContrastScreenshot() {
        val bitmap = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.rgb(25, 25, 25))
            for (y in 100 until 1100 step 24) for (x in 80 until 720) {
                bitmap.setPixel(x, y, Color.WHITE)
            }
            val warnings = analyzer.inspect(bitmap)
            assertFalse(warnings.any { it.contains("近乎单色或空白") })
            assertFalse(warnings.any { it.contains("整体对比度偏低") })
        } finally { bitmap.recycle() }
    }
}