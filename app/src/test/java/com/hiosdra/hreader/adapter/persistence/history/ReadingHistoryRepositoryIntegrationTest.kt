package com.hiosdra.hreader.adapter.persistence.history

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.BriefingRepository
import com.hiosdra.hreader.adapter.preferences.PreferenceStorage
import com.hiosdra.hreader.core.application.briefing.Response
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import io.mockk.every
import io.mockk.mockk
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingHistoryDatabase
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleContent
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleStoryLink
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.history.ArticleOpenSource
import com.hiosdra.hreader.core.application.history.ReadingSession
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = ReadingHistoryRepositoryIntegrationTestApplication::class, sdk = [35])
class ReadingHistoryRepositoryIntegrationTest {
    private val cache = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val historyDatabase = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        ReadingHistoryDatabase::class.java
    ).allowMainThreadQueries().build()
    private val history = historyDatabase.readingHistoryDao()
    private val repository = ReadingHistoryRepository(history, cache.articleHistorySourceDao())

    @Before
    fun seed() = runBlocking {
        cache.feedDao().insertFeeds(
            listOf(FeedEntity(7L, "Example Feed", "https://example.com", "https://example.com/feed.xml"))
        )
        cache.articleRecordDao().insertArticles(
            listOf(
                article(id = "1", url = "https://example.com/one", title = "First"),
                article(id = "2", url = "https://example.com/two", title = "Second", readAt = BULK_MARKED_AT),
                article(id = "3", url = "https://example.com/three", title = "Third", readAt = BULK_MARKED_AT)
            )
        )
        cache.articleContentDao().insertArticleContent(
            ArticleContent(
                entryId = 1L,
                content = "<p>Four words of text</p><figure>caption ignored</figure>",
                fetchedAt = Instant.EPOCH,
                url = "https://example.com/one",
                isPrepared = true
            )
        )
    }

    @After
    fun tearDown() {
        cache.close()
        historyDatabase.close()
    }

    @Test
    fun `sessions keep the article identity after the article leaves the cache`() = runBlocking {
        repository.recordSession(session(entryId = 1L))
        cache.articleRecordDao().clearAll()

        val stored = history.allSessions().single()
        assertEquals("https://example.com/feed.xml|https://example.com/one", stored.articleKey)
        assertEquals("First", stored.title)
        assertEquals("https://example.com/feed.xml", stored.feedUrl)
        assertEquals("Example Feed", stored.feedTitle)
        assertEquals(4, stored.wordCount)
        assertEquals(42_000L, stored.activeMillis)
        assertEquals(0.8f, stored.maxProgress)
        assertEquals("LIST", stored.source)
    }

    @Test
    fun `a checkpointed session is replaced when it ends`() = runBlocking {
        repository.recordSession(session(entryId = 1L))
        repository.recordSession(session(entryId = 1L).copy(activeDuration = Duration.ofSeconds(90), maxProgress = 1f))

        val stored = history.allSessions().single()
        assertEquals(90_000L, stored.activeMillis)
        assertEquals(1f, stored.maxProgress)
    }

    @Test
    fun `the same article in two feeds keeps separate impressions`() = runBlocking {
        cache.feedDao().insertFeeds(listOf(FeedEntity(8L, "Mirror", "https://mirror.example", "https://mirror.example/feed.xml")))
        cache.articleRecordDao().insertArticles(listOf(article(id = "4", url = "https://example.com/one", title = "First").copy(feedId = 8L)))

        repository.recordImpressions(listOf(1L, 4L), Instant.parse("2026-12-01T10:00:00Z"))

        val impressions = history.allImpressions().associateBy { it.entryId }
        assertEquals(1, impressions.getValue(1L).seenCount)
        assertEquals("https://mirror.example/feed.xml", impressions.getValue(4L).feedUrl)
        assertEquals("Mirror", impressions.getValue(4L).feedTitle)
    }

    @Test
    fun `sessions for unknown articles fall back to an entry key`() = runBlocking {
        repository.recordSession(session(entryId = 99L))

        val stored = history.allSessions().single()
        assertEquals("entry:99", stored.articleKey)
        assertNull(stored.title)
        assertNull(stored.wordCount)
    }

    @Test
    fun `repeated impressions count every appearance of an article`() = runBlocking {
        repository.recordImpressions(listOf(1L, 2L), Instant.parse("2026-12-01T10:00:00Z"))
        repository.recordImpressions(listOf(1L), Instant.parse("2026-12-01T11:00:00Z"))

        val impressions = history.allImpressions().associateBy { it.entryId }
        assertEquals(2, impressions.getValue(1L).seenCount)
        assertEquals(Instant.parse("2026-12-01T10:00:00Z").toEpochMilli(), impressions.getValue(1L).firstSeenAt)
        assertEquals(Instant.parse("2026-12-01T11:00:00Z").toEpochMilli(), impressions.getValue(1L).lastSeenAt)
        assertEquals(1, impressions.getValue(2L).seenCount)
    }

    @Test
    fun `bulk reads record every article in the batch and undo forgets them`() = runBlocking {
        repository.recordInteraction(1L, ArticleInteraction.SHARED, BULK_MARKED_AT)
        repository.recordBulkRead(BULK_MARKED_AT, ArticleInteraction.MARKED_READ_IN_BULK)

        val recorded = history.allInteractions()
        assertEquals(
            setOf(2L, 3L),
            recorded.filter { it.type == ArticleInteraction.MARKED_READ_IN_BULK.name }.map { it.entryId }.toSet()
        )

        repository.forgetBulkRead(BULK_MARKED_AT)

        assertEquals(listOf(ArticleInteraction.SHARED.name), history.allInteractions().map { it.type })
    }

    @Test
    fun `summary counts every table and reports the oldest record`() = runBlocking {
        repository.recordImpressions(listOf(1L), Instant.parse("2026-11-01T00:00:00Z"))
        repository.recordSession(session(entryId = 1L))
        repository.recordInteraction(1L, ArticleInteraction.SHARED, Instant.parse("2026-12-01T00:00:00Z"))

        val summary = repository.observeSummary().first()

        assertEquals(1, summary.sessionCount)
        assertEquals(1, summary.impressionCount)
        assertEquals(1, summary.interactionCount)
        assertEquals(Instant.parse("2026-11-01T00:00:00Z"), summary.since)
    }

    @Test
    fun `pruning removes only records older than the cutoff`() = runBlocking {
        repository.recordInteraction(1L, ArticleInteraction.SHARED, Instant.parse("2025-01-01T00:00:00Z"))
        repository.recordInteraction(1L, ArticleInteraction.SHARED, Instant.parse("2026-12-01T00:00:00Z"))
        repository.recordImpressions(listOf(1L), Instant.parse("2025-01-01T00:00:00Z"))

        val removed = repository.pruneBefore(Instant.parse("2026-01-01T00:00:00Z"))

        assertEquals(2, removed)
        assertEquals(1, history.allInteractions().size)
        assertTrue(history.allImpressions().isEmpty())
    }

    @Test
    fun `export contains every record and clear removes them`() = runBlocking {
        repository.recordSession(session(entryId = 1L))
        repository.recordImpressions(listOf(2L), Instant.parse("2026-12-01T10:00:00Z"))

        val json = repository.exportJson(Instant.parse("2026-12-02T00:00:00Z"))

        assertTrue(json.contains("\"formatVersion\": 1"))
        assertTrue(json.contains("\"url\": \"https://example.com/one\""))
        assertTrue(json.contains("\"activeSeconds\": 42.0"))
        assertTrue(json.contains("\"title\": \"Second\""))

        repository.clear()

        assertTrue(repository.observeSummary().first().isEmpty)
    }

    @Test
    fun briefingPagesPastReviewedItemsWithEqualTimestampsAndRespectsExpiry() = runBlocking {
        val storage = PreferenceStorage(RuntimeEnvironment.getApplication())
        try {
            val embedder = mockk<TextEmbedder>()
            every { embedder.modelId } returns "test"
            val source = BriefingRepository(cache.articleHistorySourceDao(), history, embedder, cache.articleMutationDao(), cache.articleStoryDao())
            val oldest = source.candidates(Instant.EPOCH, 7L).single()
            val ids = (1000L..2000L).toSet()
            cache.articleRecordDao().insertArticles(ids.map {
                article(it.toString(), "https://example.com/$it", "Story $it")
            })
            assertEquals(500, source.candidates(Instant.EPOCH, 7L).size)
            val besidesStories = source.candidates(Instant.EPOCH, 7L) { it.title.startsWith("Story") }
            assertEquals(501, besidesStories.size)
            assertTrue(oldest in besidesStories)
            repository.recordInteractions(ids, ArticleInteraction.BRIEF_REVIEWED, oldest.published)
            repository.recordInteraction(2000L, ArticleInteraction.BRIEF_REVIEWED, oldest.published.plusSeconds(1))
            val reviewed = source.reviewed(oldest.published)
            assertEquals(1001, reviewed.size)
            assertEquals(listOf(oldest), source.candidates(Instant.EPOCH, 7L, reviewed))
            assertEquals(1, source.reviewed(oldest.published.plusSeconds(1)).size)
            assertTrue(source.reviewed(oldest.published.plusSeconds(2)).isEmpty())
        } finally {
            storage.close()
        }
    }

    @Test
    fun briefingScopesUnreadAndKeepsFeedbackSeparateFromReadStatus() = runBlocking {
        val storage = PreferenceStorage(RuntimeEnvironment.getApplication())
        try {
            val embedder = mockk<TextEmbedder>()
            every { embedder.modelId } returns "test"
            val source = BriefingRepository(cache.articleHistorySourceDao(), history, embedder, cache.articleMutationDao(), cache.articleStoryDao())
            val item = source.candidates(Instant.EPOCH, null).single()
            assertEquals(1L, item.id)
            assertEquals(item, source.candidates(Instant.EPOCH, 7L).single())
            assertTrue(source.candidates(Instant.EPOCH, 8L).isEmpty())
            assertTrue(source.candidates(item.published.plusSeconds(1), null).isEmpty())

            repository.recordSession(session(2))
            repository.recordSession(session(3).copy(activeDuration = Duration.ofSeconds(2)))
            repository.recordInteraction(1, ArticleInteraction.BRIEF_LESS, item.published)
            assertEquals(setOf(item.key), source.dismissed(Instant.EPOCH))
            repository.recordInteraction(1, ArticleInteraction.BRIEF_RESET, item.published)
            assertTrue(source.dismissed(Instant.EPOCH).isEmpty())
            assertEquals("Second", source.signals(Instant.EPOCH).single().title)
            val deal = article("5", "https://example.com/five", "Google Pixel 10 drops to a record-low $499")
                .copy(status = ArticleStatus.READ, preview = "The phone is now $499 on Amazon.")
            cache.articleRecordDao().insertArticles(listOf(deal))
            repository.recordSession(session(5))
            assertEquals(deal.title, source.signals(Instant.EPOCH).single { it.promotion }.title)
            repository.recordInteraction(1, ArticleInteraction.BRIEF_KNOWN, item.published)
            assertEquals(Response.KNOWN, source.signals(Instant.EPOCH).first().response)
            repository.recordInteraction(1, ArticleInteraction.BRIEF_REVIEWED, item.published)
            assertEquals(setOf(item.key), source.reviewed(Instant.EPOCH))
            assertTrue(source.reviewed(item.published.plusSeconds(1)).isEmpty())
            repository.clear()
            assertTrue(source.signals(Instant.EPOCH).isEmpty())
            assertTrue(source.reviewed(Instant.EPOCH).isEmpty())
            assertEquals(item, source.candidates(Instant.EPOCH, null).single())

            assertEquals(setOf(1L), source.markRead(setOf(1L, 2L)))
            assertTrue(source.candidates(Instant.EPOCH, null).isEmpty())
            source.restoreUnread(setOf(1L))
            assertEquals(item, source.candidates(Instant.EPOCH, null).single())
            cache.articleRecordDao().insertArticles(listOf(article("4", "https://example.com/four", "Fourth")))
            cache.articleStoryDao().insertLinks(listOf(ArticleStoryLink(1L, 9L, 0.9f), ArticleStoryLink(4L, 9L, 0.9f)))
            assertEquals(setOf(1L, 4L), source.markRead(setOf(1L)))
            source.restoreUnread(setOf(1L, 4L))
            assertEquals(setOf(1L, 4L), source.candidates(Instant.EPOCH, null).mapTo(mutableSetOf()) { it.id })
        } finally {
            storage.close()
        }
    }

    @Test
    fun onlyListedArticlesLeftWithoutAReactionCountAsSkipped() = runBlocking {
        val storage = PreferenceStorage(RuntimeEnvironment.getApplication())
        try {
            val embedder = mockk<TextEmbedder>()
            every { embedder.modelId } returns "test"
            val source = BriefingRepository(cache.articleHistorySourceDao(), history, embedder, cache.articleMutationDao(), cache.articleStoryDao())
            val seen = Instant.parse("2026-12-01T10:00:00Z")
            val ids = (10L..19L).toList()
            cache.articleRecordDao().insertArticles(ids.map {
                val title = if (it == 19L) "Save \$80 on a watch" else "Entry $it"
                article(it.toString(), "https://example.com/$it", title)
            })
            repository.recordImpressions(ids, seen)
            repository.recordSession(session(11))
            repository.recordSession(session(12).copy(activeDuration = Duration.ofSeconds(3)))
            repository.recordSession(
                session(13).copy(activeDuration = Duration.ofSeconds(3), source = ArticleOpenSource.PAGER)
            )
            repository.recordSession(session(14).copy(source = ArticleOpenSource.PAGER))
            repository.recordInteraction(15, ArticleInteraction.MARKED_READ_IN_BULK, seen)
            repository.recordInteraction(16, ArticleInteraction.BRIEF_REVIEWED, seen)
            repository.recordInteraction(17, ArticleInteraction.MARKED_UNREAD, seen)
            repository.recordImpressions(listOf(18L), seen.plusSeconds(60))

            suspend fun titles(settledBefore: Instant, opened: Boolean) = source.glances(Instant.EPOCH, settledBefore)
                .filter { it.opened == opened }.map { it.title }.toSet()

            assertEquals(setOf("Entry 10", "Entry 13", "Entry 15"), titles(seen, opened = false))
            assertEquals(setOf("Entry 11", "Entry 14"), titles(seen, opened = true))
            assertEquals(setOf("Entry 15"), titles(seen.minusSeconds(1), opened = false))
            assertTrue(source.glances(seen.plusSeconds(86400), seen.plusSeconds(86400)).isEmpty())
        } finally {
            storage.close()
        }
    }

    private fun article(id: String, url: String, title: String, readAt: Instant? = null) = ArticleEntity(
        id = id,
        title = title,
        author = null,
        url = url,
        publishedAt = Instant.parse("2026-12-01T08:00:00Z"),
        content = "<p>Synced body</p>",
        feedId = 7L,
        readingTime = 1,
        enclosures = emptyList(),
        status = if (readAt == null) ArticleStatus.UNREAD else ArticleStatus.READ,
        readAt = readAt
    )

    private fun session(entryId: Long) = ReadingSession(
        entryId = entryId,
        source = ArticleOpenSource.LIST,
        startedAt = Instant.parse("2026-12-01T12:00:00Z"),
        endedAt = Instant.parse("2026-12-01T12:01:00Z"),
        activeDuration = Duration.ofSeconds(42),
        startProgress = 0f,
        maxProgress = 0.8f,
        endProgress = 0.6f
    )

    private companion object {
        val BULK_MARKED_AT: Instant = Instant.parse("2026-12-01T09:00:00Z")
    }
}

internal class ReadingHistoryRepositoryIntegrationTestApplication : Application()
