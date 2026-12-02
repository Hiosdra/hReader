package com.hiosdra.hreader.core.application.usecase.curation

import com.hiosdra.hreader.core.application.curation.CurationState
import com.hiosdra.hreader.core.application.curation.DigestTopicDraft
import com.hiosdra.hreader.core.application.curation.FeedTitleSample
import com.hiosdra.hreader.core.application.curation.FeedVolume
import com.hiosdra.hreader.core.application.curation.InMemoryCurationStore
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class DailyDigestUseCaseTest {
    private val now = Instant.parse("2026-12-02T18:00:00Z")
    private val today = LocalDate.of(2026, 12, 2)
    private val busyFeed = "https://busy.example/feed"
    private val quietFeed = "https://quiet.example/feed"
    private val store = InMemoryCurationStore()
    private val articles = mockk<CurationArticleSource>(relaxed = true)
    private val assistant = mockk<CurationAssistant>()
    private val useCase = DailyDigestUseCase(store, articles, assistant, Clock.fixed(now, ZoneOffset.UTC))

    private val busyArticles = List(8) { sample(it.toLong(), busyFeed, "Phone launch $it") }
    private val quietArticle = sample(50, quietFeed, "Long essay")

    @Before
    fun volumes() {
        coEvery { articles.feedVolumesSince(any()) } returns listOf(
            FeedVolume(busyFeed, 70, now.minus(Duration.ofDays(7))),
            FeedVolume(quietFeed, 6, now.minus(Duration.ofDays(7)))
        )
    }

    @Test
    fun `the digest covers busy feeds of one day and keeps unassigned articles aside`() = runBlocking {
        coEvery { articles.titlesPublishedBetween(any(), any(), any()) } returns busyArticles + quietArticle
        coEvery { assistant.groupIntoTopics(any()) } answers {
            val lines = firstArg<List<String>>()
            assertEquals(8, lines.size)
            assertFalse(lines.any { "Long essay" in it })
            Result.success(listOf(DigestTopicDraft("Phones", "Launches.", listOf(1, 2, 2, 99))))
        }

        assertEquals(CurationRunResult.Completed(1), useCase.write(today))

        val digest = store.current().digests.single()
        assertEquals(today, digest.date)
        assertEquals(8, digest.articleCount)
        assertEquals(listOf(0L, 1L), digest.topics.single().articles.map { it.entryId })
        assertEquals(6, digest.otherArticles.size)
        coVerify { articles.titlesPublishedBetween(Instant.parse("2026-12-02T00:00:00Z"), Instant.parse("2026-12-03T00:00:00Z"), any()) }
    }

    @Test
    fun `articles of one story are sent once and all join the topic`() = runBlocking {
        val story = listOf(
            sample(1, busyFeed, "Phone launch", storyId = 1),
            sample(2, "https://other.example/feed", "Phone launched", storyId = 1)
        )
        coEvery { articles.feedVolumesSince(any()) } returns listOf(
            FeedVolume(busyFeed, 70, now.minus(Duration.ofDays(7))),
            FeedVolume("https://other.example/feed", 70, now.minus(Duration.ofDays(7)))
        )
        coEvery { articles.titlesPublishedBetween(any(), any(), any()) } returns story + busyArticles.drop(3)
        coEvery { assistant.groupIntoTopics(any()) } answers {
            assertEquals(6, firstArg<List<String>>().size)
            Result.success(listOf(DigestTopicDraft("Phones", "", listOf(1))))
        }

        useCase.write(today)

        assertEquals(setOf(1L, 2L), store.current().digests.single().topics.single().articles.map { it.entryId }.toSet())
    }

    @Test
    fun `muted titles and quiet feeds leave too little for a digest`() = runBlocking {
        store.update { CurationState(rules = listOf(MuteRule("r", busyFeed, "Busy", "Phones", listOf("phone launch"), now))) }
        coEvery { articles.titlesPublishedBetween(any(), any(), any()) } returns busyArticles + quietArticle

        assertEquals(CurationRunResult.NotEnoughArticles, useCase.write(today))
        coVerify(exactly = 0) { assistant.groupIntoTopics(any()) }
    }

    @Test
    fun `a new feed is judged by the days it has been publishing`() {
        val volume = FeedVolume(busyFeed, 12, now.minus(Duration.ofHours(6)))
        assertEquals(12.0, volume.articlesPerDay(now), 0.001)
        assertEquals(3.5, FeedVolume(busyFeed, 35, now.minus(Duration.ofDays(30))).articlesPerDay(now), 0.001)
    }

    @Test
    fun `due digests are written for yesterday and today and refreshed only after enough new articles`() = runBlocking {
        coEvery { articles.titlesPublishedBetween(any(), any(), any()) } returns busyArticles
        coEvery { assistant.groupIntoTopics(any()) } returns Result.success(listOf(DigestTopicDraft("Phones", "", listOf(1))))

        assertEquals(2, useCase.refreshDueDigests().size)
        assertTrue(useCase.refreshDueDigests().isEmpty())

        coEvery { articles.titlesPublishedBetween(any(), any(), any()) } returns busyArticles +
            List(5) { sample(20L + it, busyFeed, "Tablet $it") }
        assertEquals(2, useCase.refreshDueDigests().size)
        assertEquals(0, useCase.day(today).newArticleCount)
    }

    @Test
    fun `finishing a review marks only unread topic articles and undo reopens it`() = runBlocking {
        coEvery { articles.titlesPublishedBetween(any(), any(), any()) } returns busyArticles
        coEvery { assistant.groupIntoTopics(any()) } returns Result.success(listOf(DigestTopicDraft("Phones", "", listOf(1, 2))))
        coEvery { articles.markRead(any()) } answers { firstArg<Collection<Long>>().toSet() + 42L }
        useCase.write(today)

        val changed = useCase.markTopicsRead(today, setOf(7L, 0L), markReviewed = true)

        assertEquals(setOf(0L, 42L), changed)
        coVerify { articles.markRead(setOf(0L)) }
        assertEquals(now, store.current().digests.single().reviewedAt)

        useCase.undoMarkRead(today, changed, reopen = true)

        coVerify { articles.markUnread(setOf(0L, 42L)) }
        assertNull(store.current().digests.single().reviewedAt)
    }

    private fun sample(id: Long, feedUrl: String, title: String, storyId: Long? = null) = FeedTitleSample(
        entryId = id,
        feedUrl = feedUrl,
        feedTitle = feedUrl.substringAfter("//").substringBefore("."),
        url = "https://example.com/$id",
        title = title,
        publishedAt = now.minusSeconds(id * 60),
        storyId = storyId
    )
}
