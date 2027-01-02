package com.example.stockocr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StockImageQualityAnalyzerTest {
    @Test fun warnsWhenScreenshotResolutionIsTooSmall() {
        val warnings = StockImageQualityAssessment.assess(240, 160, 0, 255, 9000.0)
        assertTrue(warnings.any { it.contains("分辨率偏低") })
    }

    @Test fun warnsWhenScreenshotIsNearlyBlank() {
        val warnings = StockImageQualityAssessment.assess(800, 1200, 18, 18, 0.0)
        assertTrue(warnings.any { it.contains("近乎单色或空白") })
    }

    @Test fun acceptsReadableHighContrastScreenshot() {
        val warnings = StockImageQualityAssessment.assess(800, 1200, 25, 255, 1200.0)
        assertFalse(warnings.any { it.contains("近乎单色或空白") })
        assertFalse(warnings.any { it.contains("整体对比度偏低") })
    }
}
