package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Test

class PpOcrInputGeometryTest {
    @Test
    fun detectorKeepsFullResolutionWhenShortSideExceeds736() {
        assertEquals(
            DetectorTensorSize(width = 2400, height = 1088),
            PpOcrInputGeometry.detector(sourceWidth = 2400, sourceHeight = 1080)
        )
    }

    @Test
    fun detectorUpscalesShortSideTo736AndRoundsToStride32() {
        assertEquals(
            DetectorTensorSize(width = 1472, height = 736),
            PpOcrInputGeometry.detector(sourceWidth = 1200, sourceHeight = 600)
        )
    }

    @Test
    fun detectorCapsLongestSideAt4000() {
        assertEquals(
            DetectorTensorSize(width = 1600, height = 4000),
            PpOcrInputGeometry.detector(sourceWidth = 2000, sourceHeight = 5000)
        )
    }

    @Test
    fun recognitionPadsShortCropsToBaseWidth() {
        assertEquals(
            RecognitionTensorSize(inputWidth = 320, resizedWidth = 144, height = 48),
            PpOcrInputGeometry.recognition(sourceWidth = 120, sourceHeight = 40)
        )
    }

    @Test
    fun recognitionExpandsTensorWidthForLongTextInsteadOfCroppingIt() {
        assertEquals(
            RecognitionTensorSize(inputWidth = 864, resizedWidth = 864, height = 48),
            PpOcrInputGeometry.recognition(sourceWidth = 720, sourceHeight = 40)
        )
    }
}
