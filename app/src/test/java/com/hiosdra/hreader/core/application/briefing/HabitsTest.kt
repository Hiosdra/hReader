package com.hiosdra.hreader.core.application.briefing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class HabitsTest {
    private val now = Instant.parse("2026-12-10T09:00:00Z")
    private val phones = floatArrayOf(1f, 0f)
    private val space = floatArrayOf(0f, 1f)

    private fun article(id: Long, feed: String, vector: FloatArray? = null) =
        BriefArticle(id, ItemKey(feed, "url$id"), feed, "Post $id", now, vector = vector)

    private fun glances(feed: String, seen: Int, opened: Int, vector: FloatArray? = null, daysAgo: Long = 2) =
        (1..seen).map {
            Glance(
                ItemKey(feed, "$feed-${vector?.first()}-$it"), "$feed entry number $it",
                now.minusSeconds(daysAgo * 86400), it <= opened, vector
            )
        }

    @Test
    fun aSourceSkippedAgainAndAgainMovesDownButStaysAvailable() {
        val habits = Habits(glances("read", 20, 10) + glances("ignored", 40, 0), now)
        val ignored = article(1, "ignored")
        val read = article(2, "read")
        assertEquals(listOf(read, ignored), selectBriefing(listOf(ignored, read), emptyList(), now, habits).map { it.lead })
        assertEquals(0.0, habits.reluctance(read), 0.0)
        assertTrue(habits.reluctance(ignored) > 0.1)
    }

    @Test
    fun aSkippedTopicMovesDownWithinASourceTheReaderLikes() {
        val history = glances("tech", 20, 12, space) + glances("tech", 20, 0, phones)
        val phone = article(1, "tech", phones)
        val rocket = article(2, "tech", space)
        val picks = selectBriefing(listOf(phone, rocket), emptyList(), now, Habits(history, now))
        assertEquals(listOf(rocket, phone), picks.map { it.lead })
    }

    @Test
    fun aFewSkipsBarelyMatter() {
        val habits = Habits(glances("read", 40, 10) + glances("new", 2, 0) + glances("ignored", 40, 0), now)
        assertTrue(habits.reluctance(article(1, "new")) < habits.reluctance(article(2, "ignored")) / 2)
    }

    @Test
    fun nothingIsLearnedBeforeTheReaderOpensAnything() {
        val habits = Habits(glances("feed", 200, 0, phones) + glances("other", 4, 4), now)
        assertEquals(0.0, habits.reluctance(article(1, "feed", phones)), 0.0)
    }

    @Test
    fun openingOnePerspectiveDoesNotCountTheOthersAsSkipped() {
        val read = glances("read", 10, 10).mapIndexed { index, glance -> glance.copy(storyId = index.toLong()) }
        val siblings = glances("sibling", 10, 0).mapIndexed { index, glance -> glance.copy(storyId = index.toLong()) }
        assertEquals(0.0, Habits(read + siblings, now).reluctance(article(1, "sibling")), 0.0)
    }

    @Test
    fun oldSkipsFade() {
        val read = glances("read", 20, 10)
        val fresh = Habits(read + glances("ignored", 20, 0), now)
        val old = Habits(read + glances("ignored", 20, 0, daysAgo = 58), now)
        assertTrue(old.reluctance(article(1, "ignored")) < fresh.reluctance(article(1, "ignored")))
    }

    @Test
    fun askingForMoreOutweighsEarlierSkips() {
        val habits = Habits(glances("read", 20, 10) + glances("ignored", 40, 0, phones), now)
        val more = Signal(ItemKey("ignored", "chosen"), "Chosen", now, Response.MORE, phones)
        val picks = selectBriefing(listOf(article(1, "read"), article(2, "ignored", phones)), listOf(more), now, habits)
        assertEquals("ignored", picks.first().lead.source)
    }

    @Test
    fun skippedOldArticlesAreStillOfferedOnAQuietDay() {
        val habits = Habits(glances("read", 20, 10) + glances("ignored", 60, 0, phones), now)
        val old = article(1, "ignored", phones).copy(published = now.minusSeconds(6 * 86400))
        assertEquals(old, selectBriefing(listOf(old), emptyList(), now, habits).single().lead)
    }

    @Test
    fun aRoutinelySkippedSourceIsNotOfferedAsADiscovery() {
        val history = glances("read", 20, 10) + glances("ignored", 40, 0)
        val signal = Signal(ItemKey("read", "old"), "Compilers", now)
        val articles = (1L..8).map { article(it, "read") } + article(20, "ignored")
        val picks = selectBriefing(articles, listOf(signal), now, Habits(history, now))
        assertTrue(picks.none { it.reason == Reason.DISCOVERY })
    }
}
