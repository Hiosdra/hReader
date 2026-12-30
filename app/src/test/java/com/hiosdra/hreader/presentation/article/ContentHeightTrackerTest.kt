package com.hiosdra.hreader.presentation.article

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContentHeightTrackerTest {
    @Test
    fun `slow images grow the page without settling it`() {
        val tracker = ContentHeightTracker()
        assertNull(tracker.update(0))
        assertEquals(ContentHeightUpdate(1800, false), tracker.update(1800))
        repeat(100) { assertNull(tracker.update(1800)) }
        assertEquals(ContentHeightUpdate(2400, false), tracker.update(2400))
        tracker.layoutReady = true
        assertEquals(ContentHeightUpdate(2400, true), tracker.update(2400))
    }

    @Test
    fun `reports changes after the page has settled`() {
        val tracker = ContentHeightTracker().apply { layoutReady = true }
        assertEquals(ContentHeightUpdate(1200, true), tracker.update(1200))
        assertNull(tracker.update(1200))
        assertEquals(ContentHeightUpdate(1400, true), tracker.update(1400))
        assertEquals(ContentHeightUpdate(1300, true), tracker.update(1300))
    }

    @Test
    fun `rounding differences do not keep resizing the page`() {
        val tracker = ContentHeightTracker(tolerancePx = 3).apply { layoutReady = true }
        assertEquals(ContentHeightUpdate(1200, true), tracker.update(1200))
        assertNull(tracker.update(1203))
        assertEquals(ContentHeightUpdate(1204, true), tracker.update(1204))
    }
}
