package com.hiosdra.hreader.presentation.article

import org.junit.Assert.assertEquals
import org.junit.Test

class ListImpressionTrackerTest {
    private val tracker = ListImpressionTracker(minVisibleMillis = 1_000)

    @Test
    fun `articles count once they stay visible for the minimum time`() {
        assertEquals(emptySet<Long>(), tracker.update(setOf(1L, 2L), nowMillis = 0))
        assertEquals(emptySet<Long>(), tracker.update(setOf(1L, 2L), nowMillis = 500))
        assertEquals(setOf(1L, 2L), tracker.update(setOf(1L, 2L), nowMillis = 1_000))
        assertEquals(emptySet<Long>(), tracker.update(setOf(1L, 2L), nowMillis = 5_000))
    }

    @Test
    fun `articles scrolled past quickly are not counted`() {
        tracker.update(setOf(1L), nowMillis = 0)
        tracker.update(setOf(2L), nowMillis = 300)

        assertEquals(emptySet<Long>(), tracker.update(setOf(3L), nowMillis = 600))
    }

    @Test
    fun `articles leaving the screen after the minimum time are counted`() {
        tracker.update(setOf(1L, 2L), nowMillis = 0)

        assertEquals(setOf(1L, 2L), tracker.update(setOf(2L), nowMillis = 1_200))
    }

    @Test
    fun `an article that comes back into view counts again`() {
        tracker.update(setOf(1L), nowMillis = 0)
        assertEquals(setOf(1L), tracker.update(setOf(1L), nowMillis = 1_000))
        tracker.update(emptySet(), nowMillis = 2_000)
        tracker.update(setOf(1L), nowMillis = 3_000)

        assertEquals(setOf(1L), tracker.update(setOf(1L), nowMillis = 4_000))
    }

    @Test
    fun `slow scrolling keeps the visibility time of articles that stay on screen`() {
        tracker.update(setOf(1L, 2L), nowMillis = 0)
        tracker.update(setOf(1L, 2L, 3L), nowMillis = 400)
        tracker.update(setOf(2L, 3L), nowMillis = 800)

        assertEquals(setOf(2L), tracker.update(setOf(2L, 3L, 4L), nowMillis = 1_100))
    }
}
