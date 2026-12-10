package com.hiosdra.hreader.adapter.persistence.history

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.history.room.InteractionEventEntity
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingHistoryDatabase
import com.hiosdra.hreader.adapter.persistence.StoryRepository
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleContent
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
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
    fun `forgetting an interaction removes only that type for that article identity`() = runBlocking {
        repository.recordInteraction(1L, ArticleInteraction.KEPT_FROM_NOISE, Instant.parse("2026-12-01T00:00:00Z"))
        repository.recordInteraction(1L, ArticleInteraction.SHARED, Instant.parse("2026-12-01T00:00:00Z"))
        history.insertInteractions(
            listOf(
                InteractionEventEntity(
                    articleKey = "https://old.example/feed|https://old.example/1",
                    entryId = 1L,
                    articleUrl = "https://old.example/1",
                    title = "Previous backend",
                    feedUrl = "https://old.example/feed",
                    feedTitle = "Old",
                    type = ArticleInteraction.KEPT_FROM_NOISE.name,
                    occurredAt = 0L
                )
            )
        )

        repository.forgetInteraction(1L, ArticleInteraction.KEPT_FROM_NOISE)

        assertEquals(
            listOf(ArticleInteraction.KEPT_FROM_NOISE.name to "Previous backend", ArticleInteraction.SHARED.name to "First"),
            history.allInteractions().map { it.type to it.title }
        )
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

    @Test
    fun `deep reads with an embedding become interest signals once`() = runBlocking {
        repository.recordSession(session(entryId = 1L))
        StoryRepository(cache.articleStoryDao()).saveEmbeddings(
            mapOf(1L to floatArrayOf(0.6f, 0.8f)),
            "model",
            Instant.parse("2026-12-01T12:00:00Z")
        )
        val profile = InterestProfileRepository(history, cache.articleStoryDao())

        assertEquals(1, profile.captureDeepReads(Instant.parse("2026-11-01T00:00:00Z"), "model"))
        assertEquals(0, profile.captureDeepReads(Instant.parse("2026-11-01T00:00:00Z"), "model"))
        cache.articleRecordDao().clearAll()

        assertEquals(listOf(0.6f, 0.8f), profile.signals("model").single().toList())
        assertTrue(profile.signals("other").isEmpty())
    }

    @Test
    fun `articles shown often across a day but never opened count as ignored`() = runBlocking {
        repeat(4) { day ->
            repository.recordImpressions(listOf(1L, 2L), Instant.parse("2026-12-0${day + 1}T10:00:00Z"))
        }
        repeat(4) { minute ->
            repository.recordImpressions(listOf(3L), Instant.parse("2026-12-01T10:0$minute:00Z"))
        }
        repository.recordSession(session(entryId = 1L))
        val urls = listOf("https://example.com/one", "https://example.com/two", "https://example.com/three")

        val ignored = repository.ignoredInList(urls, 4, Duration.ofHours(12))

        assertEquals(setOf("https://example.com/two"), ignored)
    }

    @Test
    fun `triage interactions are counted, listed by feed and found by url`() = runBlocking {
        val at = Instant.parse("2026-12-01T12:00:00Z")
        repository.recordInteraction(1L, ArticleInteraction.KEPT_FROM_NOISE, at)
        repository.recordInteraction(2L, ArticleInteraction.KEPT_FROM_NOISE, at.plusSeconds(60))
        repository.recordInteraction(2L, ArticleInteraction.MARKED_READ_AS_NOISE, at)

        val counts = repository.interactionCounts(
            listOf(ArticleInteraction.KEPT_FROM_NOISE, ArticleInteraction.MARKED_READ_AS_NOISE, ArticleInteraction.SHARED),
            at.minusSeconds(1)
        )

        assertEquals(2, counts[ArticleInteraction.KEPT_FROM_NOISE])
        assertEquals(1, counts[ArticleInteraction.MARKED_READ_AS_NOISE])
        assertEquals(0, counts[ArticleInteraction.SHARED])
        assertEquals(
            listOf("Second", "First"),
            repository.recentInteractionTitles("https://example.com/feed.xml", ArticleInteraction.KEPT_FROM_NOISE, 5)
        )
        assertEquals(
            setOf("https://example.com/one", "https://example.com/two"),
            repository.interactedArticleUrls(ArticleInteraction.KEPT_FROM_NOISE, at.minusSeconds(1))
        )
    }

    @Test
    fun `deep reads still in the cache without an embedding are offered for backfill`() = runBlocking {
        repository.recordSession(session(entryId = 1L))
        val profile = InterestProfileRepository(history, cache.articleStoryDao())

        val missing = profile.deepReadsMissingEmbedding(Instant.parse("2026-11-01T00:00:00Z"), "model", 10)

        assertEquals(listOf(1L), missing.map { it.entryId })
        assertEquals("First", missing.single().title)
    }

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
