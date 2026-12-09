package com.hiosdra.hreader.core.application.triage

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class InterestScoringTest {
    @Test
    fun `score averages the three nearest signals`() {
        val signals = listOf(
            floatArrayOf(1f, 0f),
            floatArrayOf(0.8f, 0.6f),
            floatArrayOf(0.6f, 0.8f),
            floatArrayOf(0f, 1f)
        )

        assertEquals((1f + 0.8f + 0.6f) / 3, interestScore(floatArrayOf(1f, 0f), signals), 0.0001f)
    }

    @Test
    fun `score without signals is zero`() {
        assertEquals(0f, interestScore(floatArrayOf(1f, 0f), emptyList()), 0f)
    }

    @Test
    fun `a focused profile sets a high threshold`() {
        val signals = List(20) { unit(it * 0.01) }

        assertEquals(0.99f, calibratedInterestThreshold(signals), 0.01f)
    }

    @Test
    fun `a scattered profile falls back to the floor`() {
        val signals = List(20) { index -> FloatArray(20) { if (it == index) 1f else 0f } }

        assertEquals(INTEREST_FLOOR, calibratedInterestThreshold(signals), 0f)
    }

    @Test
    fun `too few signals never qualify anything`() {
        assertEquals(1f, calibratedInterestThreshold(List(3) { unit(0.0) }), 0f)
    }

    private fun unit(angle: Double) = floatArrayOf(cos(angle).toFloat(), sin(angle).toFloat())
}
