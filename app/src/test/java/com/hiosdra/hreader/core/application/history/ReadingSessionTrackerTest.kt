package com.hiosdra.hreader.core.application.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

class ReadingSessionTrackerTest {
    private var elapsed = 0L
    private var wallClock = Instant.parse("2026-12-02T08:00:00Z")
    private val tracker = ReadingSessionTracker(
        elapsedMillis = { elapsed },
        now = { wallClock },
        idleCap = Duration.ofSeconds(60)
    )

    @Test
    fun `active time grows while the reader scrolls`() {
        tracker.open(1L, ArticleOpenSource.LIST)
        advance(10_000)
        tracker.recordProgress(1L, 0.2f)
        advance(20_000)
        tracker.recordProgress(1L, 0.6f)

        val session = tracker.close()!!

        assertEquals(Duration.ofSeconds(30), session.activeDuration)
        assertEquals(0.2f, session.startProgress)
        assertEquals(0.6f, session.maxProgress)
        assertEquals(0.6f, session.endProgress)
        assertEquals(ArticleOpenSource.LIST, session.source)
    }

    @Test
    fun `a long pause without scrolling counts only up to the idle cap`() {
        tracker.open(1L, ArticleOpenSource.LIST)
        advance(10 * 60_000)

        assertEquals(Duration.ofSeconds(60), tracker.close()!!.activeDuration)
    }

    @Test
    fun `time in the background is not counted`() {
        tracker.open(1L, ArticleOpenSource.LIST)
        advance(5_000)
        tracker.pause()
        advance(30 * 60_000)
        tracker.resume()
        advance(5_000)

        assertEquals(Duration.ofSeconds(10), tracker.close()!!.activeDuration)
    }

    @Test
    fun `opening another article finishes the previous session`() {
        tracker.open(1L, ArticleOpenSource.LIST)
        advance(3_000)
        tracker.recordProgress(1L, 1f)
        wallClock = wallClock.plusSeconds(3)

        val finished = tracker.open(2L, ArticleOpenSource.PAGER)!!

        assertEquals(1L, finished.entryId)
        assertEquals(1f, finished.maxProgress)
        assertEquals(wallClock, finished.endedAt)
        assertEquals(2L, tracker.activeEntryId)
    }

    @Test
    fun `reopening the active article keeps the current session`() {
        tracker.open(1L, ArticleOpenSource.LIST)

        assertNull(tracker.open(1L, ArticleOpenSource.PAGER))
        assertEquals(ArticleOpenSource.LIST, tracker.close()!!.source)
    }

    @Test
    fun `progress reported for neighbouring pages is ignored`() {
        tracker.open(1L, ArticleOpenSource.LIST)
        tracker.recordProgress(2L, 0.9f)

        val session = tracker.close()!!

        assertEquals(0f, session.maxProgress)
        assertEquals(0f, session.startProgress)
    }

    @Test
    fun `a session opened in the background starts counting on resume`() {
        tracker.pause()
        tracker.open(1L, ArticleOpenSource.LIST)
        advance(60_000)
        tracker.resume()
        advance(2_000)

        assertEquals(Duration.ofSeconds(2), tracker.close()!!.activeDuration)
    }

    @Test
    fun `a checkpoint keeps the session open with the same start`() {
        tracker.open(1L, ArticleOpenSource.LIST)
        advance(3_000)
        tracker.pause()

        val checkpoint = tracker.checkpoint()!!
        tracker.resume()
        advance(2_000)
        val finished = tracker.close()!!

        assertEquals(Duration.ofSeconds(3), checkpoint.activeDuration)
        assertEquals(checkpoint.startedAt, finished.startedAt)
        assertEquals(Duration.ofSeconds(5), finished.activeDuration)
    }

    @Test
    fun `closing without an open session returns nothing`() {
        assertNull(tracker.close())
    }

    private fun advance(millis: Long) {
        elapsed += millis
    }
}
