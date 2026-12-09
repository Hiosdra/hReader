package com.hiosdra.hreader.core.application.triage

import org.junit.Assert.assertEquals
import org.junit.Test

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
}
