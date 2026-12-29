package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.SyncRun
import com.hiosdra.hreader.core.application.curation.CurationState
import com.hiosdra.hreader.core.application.curation.InMemoryCurationStore
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.exception.IncompleteSyncException
import com.hiosdra.hreader.core.application.observability.ArticleSyncStats
import com.hiosdra.hreader.core.application.observability.SyncPerformanceOperation
import com.hiosdra.hreader.core.application.port.out.ArticleImageStore
import com.hiosdra.hreader.core.application.port.out.BackendIdentity
import com.hiosdra.hreader.core.application.port.out.CredibilityStore
import com.hiosdra.hreader.core.application.port.out.EntriesPage
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.core.application.port.out.SyncPerformanceTracker
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import com.hiosdra.hreader.core.application.sync.SyncCheckpoint
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import com.hiosdra.hreader.core.domain.model.DiscoveredFeed
import com.hiosdra.hreader.core.domain.model.Enclosure
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.core.domain.model.Feed
import io.mockk.mockk
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleSyncEngineIntegrationTestApplication::class, sdk = [35])
class ArticleSyncEngineIntegrationTest {
    private val fixture = EngineFixture(RuntimeEnvironment.getApplication())

    @Test
    fun `full refresh recovers missing unread pages even with recent timestamps`() = runBlocking {
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/feed.xml")
        val dao = fixture.database.articleRecordDao()
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        dao.insertArticles((1095..1100).map { article(it.toString(), ArticleStatus.UNREAD) })
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadCounts = mapOf(1L to 1100)
        fixture.backend.unreadPage = { cursor ->
            val start = cursor?.toLong() ?: 1L
            val end = minOf(start + 199, 1100L)
            EntriesPage((start..end).map { entry(it, feed) }, if (end < 1100) (end + 1).toString() else null)
        }
        fixture.backend.statusUpdater = { _, _ -> error("Recovery must not upload read statuses") }
        val previous = System.currentTimeMillis() - 60000
        fixture.preferences.setLastSyncTimestamp(previous)
        fixture.preferences.setLastFullSyncTimestamp(previous)

        fixture.engine.refreshArticles(forceFullSync = true)

        assertEquals((1..1100).map { it.toString() }.toSet(), dao.getSyncedUnreadIds().toSet())
    }

    @Test
    fun `an article arriving while the inbox downloads does not discard the sync`() = runBlocking {
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/feed.xml")
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadCounts = mapOf(1L to 3)
        fixture.backend.unreadCountsAfterDownload = mapOf(1L to 4, 2L to 1)
        fixture.backend.unreadPage = { EntriesPage((1L..3L).map { entry(it, feed) }, null) }

        fixture.engine.refreshArticles(forceFullSync = true)

        assertEquals(listOf("1", "2", "3"), fixture.database.articleRecordDao().getAllIds().sorted())
    }

    @Test
    fun `an article read elsewhere while the inbox downloads does not discard the sync`() = runBlocking {
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/feed.xml")
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadCounts = mapOf(1L to 4)
        fixture.backend.unreadCountsAfterDownload = mapOf(1L to 3)
        fixture.backend.unreadPage = { EntriesPage((1L..3L).map { entry(it, feed) }, null) }

        fixture.engine.refreshArticles(forceFullSync = true)

        assertEquals(3, fixture.database.articleRecordDao().getAllIds().size)
    }

    @Test
    fun `read articles reach the server even when the download fails`() = runBlocking {
        val feed = Feed(1L, "Feed", null, "https://example.com/feed")
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        fixture.database.articleRecordDao()
            .insertArticles(listOf(article("1", ArticleStatus.READ).copy(pendingSync = true)))
        fixture.backend.failFeeds = true
        val uploaded = mutableListOf<Long>()
        fixture.backend.statusUpdater = { ids, _ -> uploaded += ids }

        val error = runCatching { fixture.engine.refreshArticles(forceFullSync = false) }.exceptionOrNull()

        assertTrue(error is java.io.IOException)
        assertEquals(listOf(1L), uploaded)
        assertTrue(fixture.database.pendingChangeDao().getPendingStatuses().isEmpty())
    }

    @Test
    fun `a refused status upload is reported and stays queued`() = runBlocking {
        val feed = Feed(1L, "Feed", null, "https://example.com/feed")
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        fixture.database.articleRecordDao()
            .insertArticles(listOf(article("1", ArticleStatus.READ).copy(pendingSync = true)))
        fixture.backend.feeds = listOf(feed)
        val refusal = java.io.IOException("refused")
        fixture.backend.statusUpdater = { _, _ -> throw refusal }

        val result = fixture.engine.refreshArticles(forceFullSync = true)

        assertTrue(result.isPartial)
        assertEquals(refusal, result.statusUploadError)
        assertEquals(1, fixture.database.pendingChangeDao().getPendingStatuses().size)
    }

    @Test
    fun `read articles reach the server without downloading the inbox`() = runBlocking {
        val feed = Feed(1L, "Feed", null, "https://example.com/feed")
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        fixture.database.articleRecordDao()
            .insertArticles(listOf(article("1", ArticleStatus.READ).copy(pendingSync = true)))
        fixture.backend.unreadPage = { error("uploading must not download articles") }
        val uploaded = mutableListOf<Long>()
        fixture.backend.statusUpdater = { ids, _ -> uploaded += ids }

        assertEquals(null, fixture.engine.uploadReadStatuses())

        assertEquals(listOf(1L), uploaded)
        assertTrue(fixture.database.pendingChangeDao().getPendingStatuses().isEmpty())
    }

    @Test
    fun `an article reported as read stays read when an interrupted download resumes`() = runBlocking {
        val feed = Feed(1L, "Feed", null, "https://example.com/feed")
        val dao = fixture.database.articleRecordDao()
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        dao.insertArticles(listOf(article("1", ArticleStatus.UNREAD)))
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadPage = { cursor ->
            if (cursor == null) EntriesPage(listOf(entry(1L, feed)), "next") else throw java.io.IOException("offline")
        }
        assertTrue(runCatching { fixture.engine.refreshArticles(forceFullSync = false) }.isFailure)

        dao.insertArticles(listOf(article("1", ArticleStatus.READ).copy(pendingSync = true)))
        fixture.engine.uploadReadStatuses()
        fixture.backend.unreadPage = { cursor ->
            check(cursor == "next") { "the download must continue where it stopped" }
            EntriesPage(listOf(entry(2L, feed)), null)
        }
        fixture.engine.refreshArticles(forceFullSync = false)

        assertEquals(ArticleStatus.READ, dao.getArticlesImmediate(listOf("1")).single().status)
        assertEquals(listOf("2"), dao.getSyncedUnreadIds())
    }

    @After
    fun tearDown() {
        fixture.database.close()
    }

    @Test
    fun `six results cannot evict an inbox when the server still reports 1100 unread`() = runBlocking {
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/feed.xml")
        val dao = fixture.database.articleRecordDao()
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        dao.insertArticles((1..1100).map { article(it.toString(), ArticleStatus.UNREAD) })
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadCounts = mapOf(1L to 1100)
        fixture.backend.unreadPage = { EntriesPage((1L..6L).map { entry(it, feed) }, null) }
        val previous = System.currentTimeMillis() - 60000
        fixture.preferences.setLastSyncTimestamp(previous)
        fixture.preferences.setLastFullSyncTimestamp(previous)

        val failure = runCatching { fixture.engine.refreshArticles(forceFullSync = true) }.exceptionOrNull()

        assertTrue(failure is IncompleteSyncException)
        assertEquals(1100, dao.getSyncedUnreadIds().size)
        assertEquals(previous, fixture.preferences.getLastSyncTimestamp())
        assertNull(fixture.preferences.getSyncCheckpoint())
        fixture.backend.unreadCounts = mapOf(1L to 6)
        fixture.engine.refreshArticles(forceFullSync = false)
        assertTrue(fixture.backend.incrementalCalls.isEmpty())
        assertEquals(6, dao.getSyncedUnreadIds().size)
    }

    @Test
    fun `full sync persists partial pages and removes only missing synced unread articles`() = runBlocking {
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/feed.xml")
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        fixture.database.articleRecordDao().insertArticles(
            listOf(
                article("1", ArticleStatus.UNREAD),
                article("2", ArticleStatus.READ, readAt = Instant.now())
            )
        )
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadPage = { cursor ->
            if (cursor == null) {
                EntriesPage(listOf(entry(3L, feed)), "page-2")
            } else {
                EntriesPage(listOf(entry(4L, feed)), null)
            }
        }

        val result = fixture.engine.refreshArticles(forceFullSync = true)

        assertEquals(listOf("2", "3", "4"), fixture.database.articleRecordDao().getAllIds().sorted())
        assertEquals(2, result.newArticles)
        assertEquals(setOf(1L), result.activeFeedIds)
        assertEquals(0, stagedCount())
        assertTrue(fixture.preferences.getLastFullSyncTimestamp() > 0L)
        assertNull(fixture.preferences.getSyncCheckpoint())
    }

    @Test
    fun `new articles matching an accepted mute rule arrive read and queued for the server`() = runBlocking {
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/feed.xml")
        fixture.curation.update {
            CurationState(
                rules = listOf(
                    MuteRule("rule", feed.feedUrl, feed.title, "Third", listOf("article 3"), Instant.EPOCH)
                )
            )
        }
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadPage = { EntriesPage(listOf(entry(3L, feed), entry(4L, feed)), null) }

        fixture.engine.refreshArticles(forceFullSync = true)

        val stored = fixture.database.articleRecordDao().getArticlesImmediate(listOf("3", "4")).associateBy { it.id }
        assertEquals(ArticleStatus.READ, stored.getValue("3").status)
        assertTrue(stored.getValue("3").pendingSync)
        assertEquals(ArticleStatus.UNREAD, stored.getValue("4").status)
    }

    @Test
    fun `incremental sync preserves articles outside the changed page`() = runBlocking {
        val now = System.currentTimeMillis()
        fixture.preferences.storedLastSyncTimestamp = now - 30 * 60 * 1000L
        fixture.preferences.storedLastFullSyncTimestamp = now - 2 * 24 * 60 * 60 * 1000L
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/feed.xml")
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        fixture.database.articleRecordDao().insertArticles(
            listOf(article("1", ArticleStatus.UNREAD), article("2", ArticleStatus.UNREAD))
        )
        fixture.backend.feeds = listOf(feed)
        fixture.backend.incrementalPage = EntriesPage(listOf(entry(3L, feed)), null)
        fixture.backend.unreadPage = { error("incremental run must not call the full endpoint") }

        val result = fixture.engine.refreshArticles(forceFullSync = false)

        assertTrue(result.successfulFeedIds.contains(1L))
        assertEquals(listOf("1", "2", "3"), fixture.database.articleRecordDao().getAllIds().sorted())
        assertEquals(1, fixture.backend.incrementalCalls.size)
        assertTrue(
            fixture.backend.incrementalCalls.single() <
                Instant.ofEpochMilli(fixture.preferences.storedLastSyncTimestamp)
        )
    }

    @Test
    fun `cancellation keeps staged pages hidden and resume publishes all pages together`() = runBlocking {
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/feed.xml")
        fixture.backend.unreadPage = { cursor ->
            if (cursor == null) {
                EntriesPage(listOf(entry(7L, feed)), "page-2")
            } else {
                throw CancellationException("cancelled")
            }
        }

        val failure = runCatching {
            fixture.engine.refreshArticles(forceFullSync = true)
        }.exceptionOrNull()

        assertTrue(failure is CancellationException)
        assertTrue(fixture.database.articleRecordDao().getAllIds().isEmpty())
        assertEquals("page-2", fixture.preferences.getSyncCheckpoint()?.cursor)
        assertEquals(1, stagedCount())
        assertEquals(0L, fixture.preferences.getLastSyncTimestamp())

        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadPage = { cursor ->
            assertEquals("page-2", cursor)
            EntriesPage(listOf(entry(8L, feed)), null)
        }
        val result = fixture.engine.refreshArticles(forceFullSync = false)
        assertEquals(2, result.newArticles)
        assertEquals(listOf("7", "8"), fixture.database.articleRecordDao().getAllIds().sorted())
        assertEquals(0, stagedCount())
    }

    @Test
    fun `a failed feed fetch leaves incremental changes invisible`() = runBlocking {
        val feed = Feed(1L, "Old", null, "https://example.com/feed")
        val dao = fixture.database.articleRecordDao()
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        dao.insertArticles(listOf(article("1", ArticleStatus.UNREAD)))
        val previous = System.currentTimeMillis() - 60000
        fixture.preferences.setLastSyncTimestamp(previous)
        fixture.preferences.setLastFullSyncTimestamp(previous)
        fixture.backend.incrementalPage = EntriesPage(
            listOf(entry(1L, feed).copy(status = ArticleStatus.READ), entry(2L, feed)), null
        )
        fixture.backend.failFeeds = true
        val error = runCatching { fixture.engine.refreshArticles(forceFullSync = false) }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        assertEquals(listOf("1"), dao.getAllIds())
        assertEquals(listOf("1"), dao.getSyncedUnreadIds())
        assertEquals(previous, fixture.preferences.getLastSyncTimestamp())
    }

    @Test
    fun `local read while downloading wins over staged unread`() = runBlocking {
        val feed = Feed(1L, "Feed", null, "https://example.com/feed")
        val dao = fixture.database.articleRecordDao()
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        dao.insertArticles(listOf(article("1", ArticleStatus.UNREAD)))
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadPage = { cursor ->
            if (cursor == null) {
                EntriesPage(listOf(entry(1L, feed), entry(2L, feed)), "next")
            } else {
                assertEquals(listOf("1"), dao.getAllIds())
                fixture.database.articleMutationDao().updateStatusForIds(listOf("1"), ArticleStatus.READ, Instant.now())
                EntriesPage(listOf(entry(3L, feed)), null)
            }
        }
        fixture.engine.refreshArticles(forceFullSync = true)
        val local = dao.getArticlesImmediate(listOf("1")).single()
        assertTrue(local.pendingSync)
        assertEquals(ArticleStatus.READ, local.status)
        assertEquals(listOf("2", "3"), dao.getSyncedUnreadIds().sorted())
    }

    @Test
    fun `superseded run cannot publish or remove another runs staging data`() = runBlocking {
        val feed = Feed(1L, "Feed", null, "https://example.com/feed")
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadPage = { EntriesPage(listOf(entry(1L, feed)), null) }
        fixture.backend.beforeFeeds = {
            fixture.database.stagingDao().start(SyncRun("new"))
        }
        val error = runCatching { fixture.engine.refreshArticles(forceFullSync = true) }.exceptionOrNull()
        assertTrue(error is CancellationException)
        assertTrue(fixture.database.stagingDao().isCurrent("new"))
        assertTrue(fixture.database.articleRecordDao().getAllIds().isEmpty())
    }

    @Test
    fun `a write failure in the second batch rolls back feeds and articles without uploading pending changes`() = runBlocking {
        val feed = Feed(1L, "Old", null, "https://example.com/feed")
        val dao = fixture.database.articleRecordDao()
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        dao.insertArticles(listOf(article("1", ArticleStatus.READ).copy(pendingSync = true)))
        fixture.database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_publish BEFORE INSERT ON articles WHEN NEW.id = '139' " +
                "BEGIN SELECT RAISE(ABORT, 'publish interrupted'); END"
        )
        fixture.backend.feeds = listOf(feed.copy(title = "New"))
        fixture.backend.unreadPage = { EntriesPage((100L..139L).map { entry(it, feed) }, null) }
        var uploads = 0
        fixture.backend.statusUpdater = { _, _ -> uploads++ }

        val error = runCatching { fixture.engine.refreshArticles(forceFullSync = true) }.exceptionOrNull()
        assertTrue(error != null)
        assertEquals(40, stagedCount())
        assertEquals(listOf("1"), dao.getAllIds())
        assertEquals("Old", fixture.database.feedDao().getFeedById(1L)?.title)
        assertTrue(dao.getArticlesImmediate(listOf("1")).single().pendingSync)
        assertEquals(0, uploads)
        assertEquals(0L, fixture.preferences.getLastSyncTimestamp())
    }

    @Test
    fun `a pending status reversed during the download never uploads its obsolete value`() = runBlocking {
        val feed = Feed(1L, "Feed", null, "https://example.com/feed")
        val dao = fixture.database.articleRecordDao()
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        dao.insertArticles(listOf(article("1", ArticleStatus.READ).copy(pendingSync = true)))
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadPage = {
            fixture.database.articleMutationDao().updateStatusForIds(listOf("1"), ArticleStatus.UNREAD, null)
            EntriesPage(emptyList(), null)
        }
        var uploads = 0
        fixture.backend.statusUpdater = { _, _ -> uploads++ }
        fixture.engine.refreshArticles(forceFullSync = true)
        assertEquals(0, uploads)
        assertEquals(ArticleStatus.UNREAD, fixture.database.pendingChangeDao().getPendingStatuses().single().status)
    }

    @Test
    fun `a local status change during push remains queued`() = runBlocking {
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/feed.xml")
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        fixture.database.articleRecordDao().insertArticles(listOf(article("10", ArticleStatus.READ)))
        fixture.database.articleMutationDao().updateStatusForIds(listOf("10"), ArticleStatus.UNREAD, null)
        fixture.backend.feeds = listOf(feed)
        fixture.backend.unreadPage = { EntriesPage(emptyList(), null) }
        val pushed = CompletableDeferred<Unit>()
        val releasePush = CompletableDeferred<Unit>()
        fixture.backend.statusUpdater = { _, _ ->
            pushed.complete(Unit)
            releasePush.await()
        }

        val sync = launch { fixture.engine.refreshArticles(forceFullSync = false) }
        pushed.await()
        fixture.database.articleMutationDao().updateStatusForIds(
            listOf("10"),
            ArticleStatus.READ,
            Instant.now()
        )
        releasePush.complete(Unit)
        sync.join()

        val pending = fixture.database.pendingChangeDao().getPendingStatuses()
        assertEquals(1, pending.size)
        assertEquals(ArticleStatus.READ, pending.single().status)
    }

    @Test
    fun `incremental sync refetches feeds when a new subscription appears mid-download`() = runBlocking {
        val existingFeed = Feed(1L, "Existing", "https://example.com", "https://example.com/1.xml")
        val newFeed = Feed(2L, "New Feed", "https://example.com", "https://example.com/2.xml")
        fixture.database.feedDao().insertFeeds(listOf(existingFeed.toArticleFeedEntity()))
        val previous = System.currentTimeMillis() - 60_000L
        fixture.preferences.setLastSyncTimestamp(previous)
        fixture.preferences.setLastFullSyncTimestamp(previous)
        var feedCalls = 0
        fixture.backend.feedsProvider = {
            feedCalls++
            if (feedCalls == 1) listOf(existingFeed) else listOf(existingFeed, newFeed)
        }
        fixture.backend.incrementalPage = EntriesPage(listOf(entry(10L, newFeed)), null)

        val result = fixture.engine.refreshArticles(forceFullSync = false)

        assertEquals(2, feedCalls)
        assertEquals(setOf(1L, 2L), result.activeFeedIds)
        assertEquals(listOf("10"), fixture.database.articleRecordDao().getAllIds())
    }

    @Test
    fun `incremental sync does not cancel page download when early feed fetch fails`() = runBlocking {
        val feed = Feed(1L, "Feed", "https://example.com", "https://example.com/1.xml")
        fixture.database.feedDao().insertFeeds(listOf(feed.toArticleFeedEntity()))
        val previous = System.currentTimeMillis() - 60_000L
        fixture.preferences.setLastSyncTimestamp(previous)
        fixture.preferences.setLastFullSyncTimestamp(previous)
        val feedFailed = CompletableDeferred<Unit>()
        fixture.backend.beforeFeeds = {
            feedFailed.complete(Unit)
            throw java.io.IOException("Transient feed error")
        }
        var pagesFinished = false
        fixture.backend.incrementalPageProvider = {
            feedFailed.await()
            pagesFinished = true
            EntriesPage(listOf(entry(11L, feed)), null)
        }

        val error = runCatching { fixture.engine.refreshArticles(forceFullSync = false) }.exceptionOrNull()

        assertTrue(error is java.io.IOException)
        assertTrue(pagesFinished)
        assertEquals(1, stagedCount())
    }

    private suspend fun stagedCount(): Int = fixture.database.openHelper.readableDatabase
        .query("SELECT COUNT(*) FROM staged_articles")
        .use { cursor ->
            check(cursor.moveToFirst())
            cursor.getInt(0)
        }

    private fun article(
        id: String,
        status: ArticleStatus,
        readAt: Instant? = null
    ) = ArticleEntity(
        id = id,
        title = "Article $id",
        author = null,
        url = "https://example.com/$id",
        publishedAt = Instant.parse("2026-09-01T00:00:00Z"),
        content = "Body $id",
        fullContent = null,
        preview = "Body $id",
        feedId = 1L,
        readingTime = null,
        enclosures = emptyList(),
        status = status,
        pendingSync = false,
        readAt = readAt,
        backlogFetchedAt = null
    )

    private fun entry(id: Long, feed: Feed) = Entry(
        id = id,
        title = "Article $id",
        author = "Author",
        url = "https://example.com/$id",
        publishedAt = Instant.parse("2026-09-02T00:00:00Z"),
        content = "Body $id",
        preview = null,
        feed = feed,
        readingTime = 2,
        enclosures = listOf(Enclosure("https://example.com/$id.jpg", "image/jpeg")),
        status = ArticleStatus.UNREAD
    )
}

private class EngineFixture(context: Context) {
    val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    val backend = TestFeedBackend()
    val preferences = TestSyncPreferences()
    private val identity = FixedBackendIdentity()
    private val images = mockk<ArticleImageStore>(relaxed = true)
    private val credibility = mockk<CredibilityStore>(relaxed = true)
    val curation = InMemoryCurationStore()
    private val persistence = ArticleSyncPersistence(
        articleRecordDao = database.articleRecordDao(),
        articleContentDao = database.articleContentDao(),
        feedDao = database.feedDao(),
        stagingDao = database.stagingDao(),
        db = database,
        imageStore = images,
        credibilityStore = credibility,
        boilerplate = FeedBoilerplateSource.None,
        curation = curation
    )
    val engine = ArticleSyncEngine(
        persistence = persistence,
        pendingStatusUploader = PendingArticleStatusUploader(
            api = backend,
            backendIdentity = identity,
            pendingChanges = PendingChangeRepository(database.pendingChangeDao())
        ),
        offlineBacklogTopUp = OfflineBacklogTopUp(
            articleStats = database.articleStatsDao(),
            articleRecordDao = database.articleRecordDao(),
            api = backend,
            persistence = persistence,
            preferences = preferences,
            performance = NoOpSyncPerformance,
            backendIdentity = identity
        ),
        retentionCoordinator = ArticleRetentionCoordinator(
            ArticleRetentionRepository(database.articleRetentionDao())
        ),
        api = backend,
        preferences = preferences,
        performance = NoOpSyncPerformance,
        backendIdentity = identity
    )
}

private class TestFeedBackend : FeedBackend {
    override val reportsReadChanges = true
    var feeds: List<Feed> = emptyList()
    var feedsProvider: (suspend () -> List<Feed>)? = null
    var unreadPage: suspend (String?) -> EntriesPage = { EntriesPage(emptyList(), null) }
    var incrementalPage: EntriesPage = EntriesPage(emptyList(), null)
    var incrementalPageProvider: (suspend () -> EntriesPage)? = null
    var statusUpdater: suspend (List<Long>, ArticleStatus) -> Unit = { _, _ -> }
    val incrementalCalls = mutableListOf<Instant>()

    override suspend fun getUnreadEntries(limit: Int, cursor: String?): EntriesPage = unreadPage(cursor)

    override suspend fun getEntriesChangedAfter(
        changedAfter: Instant,
        limit: Int,
        cursor: String?
    ): EntriesPage {
        incrementalCalls += changedAfter
        return incrementalPageProvider?.invoke() ?: incrementalPage
    }

    override suspend fun getRecentEntries(limit: Int, cursor: String?): EntriesPage = EntriesPage(emptyList(), null)

    var failFeeds = false
    var beforeFeeds: suspend () -> Unit = {}

    override suspend fun getFeeds(): List<Feed> {
        beforeFeeds()
        if (failFeeds) throw java.io.IOException("Feed request failed")
        return feedsProvider?.invoke() ?: feeds
    }

    var unreadCounts: Map<Long, Int> = emptyMap()
    var unreadCountsAfterDownload: Map<Long, Int>? = null
    private var unreadCountCalls = 0
    override suspend fun getUnreadCounts(): Map<Long, Int> =
        if (unreadCountCalls++ == 0) unreadCounts else unreadCountsAfterDownload ?: unreadCounts

    override suspend fun createFeed(feedUrl: String) = Unit

    override suspend fun deleteFeed(feedId: Long) = Unit

    override suspend fun renameFeed(feedId: Long, title: String) = Unit

    override suspend fun setFullContentFetching(feedId: Long, enabled: Boolean) = Unit

    override suspend fun discoverFeeds(url: String): List<DiscoveredFeed> = emptyList()

    override suspend fun updateEntriesStatus(entryIds: List<Long>, status: ArticleStatus) {
        statusUpdater(entryIds, status)
    }

    override suspend fun fetchFullContent(entryId: Long, articleUrl: String?): String? = null

    override suspend fun getFeedIconSources(): Map<Long, String> = emptyMap()

    override suspend fun fetchFeedIcon(source: String): ByteArray? = null

    override suspend fun verifyConnection(): Int = 200
}

private class FixedBackendIdentity : BackendIdentity {
    override fun isComplete(): Boolean = true

    override fun cacheOwnerKey(): String = "owner"
}

private class TestSyncPreferences(
    var checkpoint: SyncCheckpoint? = null,
    var storedLastSyncTimestamp: Long = 0L,
    var storedLastFullSyncTimestamp: Long = 0L
) : SyncPreferences by mockk<SyncPreferences>(relaxed = true) {
    override fun getLastSyncTimestamp(): Long = storedLastSyncTimestamp

    override fun setLastSyncTimestamp(timestamp: Long) {
        storedLastSyncTimestamp = timestamp
    }

    override fun getLastFullSyncTimestamp(): Long = storedLastFullSyncTimestamp

    override fun setLastFullSyncTimestamp(timestamp: Long) {
        storedLastFullSyncTimestamp = timestamp
    }

    override fun getCacheOwnerKey(): String = "owner"

    override fun getSyncCheckpoint(): SyncCheckpoint? = checkpoint

    override fun setSyncCheckpoint(checkpoint: SyncCheckpoint) {
        this.checkpoint = checkpoint
    }

    override fun clearSyncCheckpoint() {
        checkpoint = null
    }

    override fun getOfflineBacklogTarget(): Int = 0
}

private object NoOpSyncPerformance : SyncPerformanceTracker {
    override suspend fun <T> measureSyncTime(operation: SyncPerformanceOperation, block: suspend () -> T): T =
        block()

    override fun logBatchInfo(batchSize: Int, totalArticles: Int) = Unit

    override fun logArticleSyncStats(stats: ArticleSyncStats) = Unit

    override fun logSyncMode(isIncremental: Boolean, lastSyncTime: Long?) = Unit
}

private fun Feed.toArticleFeedEntity() = FeedEntity(
    id = id,
    title = title,
    siteUrl = siteUrl,
    feedUrl = feedUrl,
    preloadAiOverview = preloadAiOverview,
    autoMarkRead = autoMarkRead
)

internal class ArticleSyncEngineIntegrationTestApplication : Application()
