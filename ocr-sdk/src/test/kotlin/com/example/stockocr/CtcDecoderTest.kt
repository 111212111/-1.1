package com.example.stockocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CtcDecoderTest {
    @Test
    fun calculatesSoftmaxProbabilityFromLogits() {
        // P(character) = exp(ln 3) / (exp(0) + exp(ln 3)) = 0.75.
        val (text, confidence) = CtcDecoder.decode(
            floatArrayOf(0f, kotlin.math.ln(3f)),
            timeSteps = 1,
            classes = 2,
            dictionary = listOf("A")
        )

        assertEquals("A", text)
        assertEquals(0.75f, confidence, 0.0001f)
    }

    @Test
    fun collapsesAdjacentRepeatsButKeepsCharactersSeparatedByBlank() {
        val (text, _) = CtcDecoder.decode(
            floatArrayOf(
                0f, 4f, 0f,
                4f, 0f, 0f,
                0f, 4f, 0f
            ),
            timeSteps = 3,
            classes = 3,
            dictionary = listOf("A", "B")
        )

        assertEquals("AA", text)
    }

    @Test
    fun blankOnlyOutputHasZeroConfidence() {
        val (text, confidence) = CtcDecoder.decode(
            floatArrayOf(3f, 0f),
            timeSteps = 1,
            classes = 2,
            dictionary = listOf("A")
        )

        assertEquals("", text)
        assertEquals(0f, confidence, 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDictionaryAndModelClassMismatch() {
        CtcDecoder.decode(floatArrayOf(0f, 1f, 2f), 1, 3, listOf("A"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMismatchedTensorShape() {
        CtcDecoder.decode(floatArrayOf(0f, 1f), 2, 2, listOf("A"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonFiniteLogits() {
        CtcDecoder.decode(floatArrayOf(Float.NaN, 1f), 1, 2, listOf("A"))
    }
}
