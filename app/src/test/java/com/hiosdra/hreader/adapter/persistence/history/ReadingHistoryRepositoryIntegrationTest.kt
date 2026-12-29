package com.hiosdra.hreader.adapter.persistence.history

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingHistoryDatabase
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
    fun `an exported history can be restored and importing it again adds nothing`() = runBlocking {
        repository.recordSession(session(entryId = Long.MAX_VALUE))
        repository.recordSession(session(entryId = 1L))
        repository.recordImpressions(listOf(2L), Instant.parse("2026-12-01T10:00:00Z"))
        repository.recordImpressions(listOf(2L), Instant.parse("2026-12-01T11:00:00Z"))
        repository.recordInteraction(1L, ArticleInteraction.SHARED, Instant.parse("2026-12-01T12:00:00Z"))
        val exportedAt = Instant.parse("2026-12-02T00:00:00Z")
        val json = repository.exportJson(exportedAt)

        repository.clear()
        repeat(2) { repository.importJson(json, IMPORT_CUTOFF) }

        assertEquals(json, repository.exportJson(exportedAt))
    }

    @Test
    fun `importing merges with newer impressions already on the device`() = runBlocking {
        repeat(3) { repository.recordImpressions(listOf(1L), Instant.parse("2026-12-01T10:00:00Z")) }
        val json = repository.exportJson(Instant.EPOCH)
        repository.clear()
        repository.recordImpressions(listOf(1L), Instant.parse("2026-12-05T10:00:00Z"))

        repository.importJson(json, IMPORT_CUTOFF)

        val merged = history.allImpressions().single()
        assertEquals(3, merged.seenCount)
        assertEquals(Instant.parse("2026-12-01T10:00:00Z").toEpochMilli(), merged.firstSeenAt)
        assertEquals(Instant.parse("2026-12-05T10:00:00Z").toEpochMilli(), merged.lastSeenAt)
    }

    @Test
    fun `importing skips records past the retention period`() = runBlocking {
        repository.recordInteraction(1L, ArticleInteraction.SHARED, IMPORT_CUTOFF.minusSeconds(1))
        val json = repository.exportJson(Instant.EPOCH)
        repository.clear()

        repository.importJson(json, IMPORT_CUTOFF)

        assertTrue(history.allInteractions().isEmpty())
    }

    @Test
    fun `a damaged or unknown file changes nothing`() = runBlocking {
        repository.recordSession(session(entryId = 1L))
        repository.recordInteraction(1L, ArticleInteraction.SHARED, Instant.parse("2026-12-01T12:00:00Z"))
        val json = repository.exportJson(Instant.EPOCH)
        repository.clear()

        listOf(
            json.replace("\"formatVersion\": 1", "\"formatVersion\": 2"),
            json.replace("\"occurredAt\": \"2026-12-01T12:00:00Z\"", "\"occurredAt\": \"yesterday\""),
            json.dropLast(5),
            "{}"
        ).forEach { damaged ->
            assertTrue(runCatching { repository.importJson(damaged, IMPORT_CUTOFF) }.isFailure)
        }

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
        val IMPORT_CUTOFF: Instant = Instant.parse("2025-12-02T00:00:00Z")
        val BULK_MARKED_AT: Instant = Instant.parse("2026-12-01T09:00:00Z")
    }
}

internal class ReadingHistoryRepositoryIntegrationTestApplication : Application()
