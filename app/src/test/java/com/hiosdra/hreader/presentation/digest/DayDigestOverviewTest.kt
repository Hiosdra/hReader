package com.hiosdra.hreader.presentation.digest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DayDigestOverviewTest {
    private val today = LocalDate.of(2026, 12, 2)
    private val overview = DayDigestOverview(
        today = today,
        topicCounts = mapOf(today to 4, today.minusDays(1) to 6),
        reviewedDates = setOf(today.minusDays(1))
    )

    @Test
    fun `days with a digest show its topics or that it was reviewed`() {
        assertEquals(DayDigestChip.Topics(4), overview.chipFor(today, loadedArticles = 0))
        assertEquals(DayDigestChip.Reviewed, overview.chipFor(today.minusDays(1), loadedArticles = 0))
    }

    @Test
    fun `a digest is offered only for recent busy days`() {
        assertEquals(DayDigestChip.Create, overview.chipFor(today.minusDays(2), loadedArticles = 10))
        assertNull(overview.chipFor(today.minusDays(2), loadedArticles = 3))
        assertNull(overview.chipFor(today.minusDays(7), loadedArticles = 50))
    }
}
