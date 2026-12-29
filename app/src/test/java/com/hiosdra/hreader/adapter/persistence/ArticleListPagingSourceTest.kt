package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import androidx.paging.PagingSource
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleListPagingSourceTestApplication::class, sdk = [35])
class ArticleListPagingSourceTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    )
        .addCallback(AppDatabase.ftsTriggerCallback)
        .allowMainThreadQueries()
        .build()
    private val repository = ArticleQueryRepository(
        database.articleQueryDao(),
        database.feedDao(),
        database.invalidationTracker
    )
    private val sessionStart = Instant.parse("2026-12-29T12:00:00Z")

    @After
    fun tearDown() = database.close()

    @Test
    fun `pages refresh append and prepend without losing or duplicating articles`() = runBlocking {
        seed(95)
        val source = repository.createPagingSource(ArticleListQuery(sessionStart = sessionStart))

        val first = source.load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 40, placeholdersEnabled = false)
        ) as PagingSource.LoadResult.Page
        assertEquals(40, first.data.size)
        assertNull(first.prevKey)
        assertEquals(40, first.nextKey)
        assertEquals("1", first.data.first().id)
        assertEquals("40", first.data.last().id)

        val second = source.load(
            PagingSource.LoadParams.Append(key = first.nextKey!!, loadSize = 40, placeholdersEnabled = false)
        ) as PagingSource.LoadResult.Page
        assertEquals(40, second.data.size)
        assertEquals(40, second.prevKey)
        assertEquals(80, second.nextKey)
        assertEquals("41", second.data.first().id)

        val third = source.load(
            PagingSource.LoadParams.Append(key = second.nextKey!!, loadSize = 40, placeholdersEnabled = false)
        ) as PagingSource.LoadResult.Page
        assertEquals(15, third.data.size)
        assertEquals(80, third.prevKey)
        assertNull(third.nextKey)
        assertEquals("95", third.data.last().id)

        val back = source.load(
            PagingSource.LoadParams.Prepend(key = 40, loadSize = 40, placeholdersEnabled = false)
        ) as PagingSource.LoadResult.Page
        assertEquals(40, back.data.size)
        assertNull(back.prevKey)
        assertEquals(40, back.nextKey)
        assertEquals("1", back.data.first().id)
    }

    @Test
    fun `search finds both FTS-only matches and feed-title matches`() = runBlocking {
        database.feedDao().insertFeeds(
            listOf(
                FeedEntity(1L, "Regular News", null, "https://example.com/1"),
                FeedEntity(2L, "Astronomy Digest", null, "https://example.com/2")
            )
        )
        database.articleRecordDao().insertArticles(
            listOf(
                article(1, feedId = 1L, title = "Nebula Discovery"),
                article(2, feedId = 2L, title = "Weekly Roundup"),
                article(3, feedId = 1L, title = "Garden Notes")
            )
        )

        val ftsOnly = repository.createPagingSource(
            ArticleListQuery(sessionStart = sessionStart, searchQuery = "nebula")
        ).load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 40, placeholdersEnabled = false)
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf("1"), ftsOnly.data.map { it.id })

        val byFeedTitle = repository.createPagingSource(
            ArticleListQuery(sessionStart = sessionStart, searchQuery = "astronomy")
        ).load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 40, placeholdersEnabled = false)
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf("2"), byFeedTitle.data.map { it.id })
    }

    @Test
    fun `database mutation invalidates active paging source`() = runBlocking {
        seed(5)
        val source = repository.createPagingSource(ArticleListQuery(sessionStart = sessionStart))
        var invalidated = false
        source.registerInvalidatedCallback { invalidated = true }

        source.load(PagingSource.LoadParams.Refresh(key = null, loadSize = 40, placeholdersEnabled = false))
        database.articleMutationDao().updateStatusForIds(listOf("1"), ArticleStatus.READ, sessionStart)
        database.invalidationTracker.refreshAsync()

        val deadline = System.currentTimeMillis() + 2_000L
        while (!invalidated && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertTrue(invalidated)
    }

    @Test
    fun `invalidation registration runs off caller thread and catches writes before query completes`() = runBlocking {
        seed(5)
        val mainExecutor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "fake-main") }
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val queryEntered = CompletableDeferred<Unit>()
        val releaseQuery = CompletableDeferred<Unit>()
        try {
            val source = ArticleListPagingSource(
                invalidationTracker = database.invalidationTracker,
                observerScope = observerScope,
                tables = arrayOf("articles")
            ) { limit, offset ->
                queryEntered.complete(Unit)
                releaseQuery.await()
                database.articleQueryDao().loadAllArticlesPage(
                    includeRead = false,
                    sessionStart = sessionStart,
                    limit = limit,
                    offset = offset
                )
            }
            var invalidated = false
            source.registerInvalidatedCallback { invalidated = true }

            val loadJob = launch(mainDispatcher) {
                val result = source.load(
                    PagingSource.LoadParams.Refresh(key = null, loadSize = 40, placeholdersEnabled = false)
                )
                assertTrue(result is PagingSource.LoadResult.Invalid)
            }
            queryEntered.await()
            database.articleMutationDao().updateStatusForIds(listOf("1"), ArticleStatus.READ, sessionStart)
            database.invalidationTracker.refreshAsync()

            val deadline = System.currentTimeMillis() + 2_000L
            while (!invalidated && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            assertTrue(invalidated)
            releaseQuery.complete(Unit)
            loadJob.join()
        } finally {
            observerScope.cancel()
            mainDispatcher.close()
        }
    }

    @Test
    fun `invalidating before first load returns invalid without hanging`() = runBlocking {
        seed(3)
        val source = repository.createPagingSource(ArticleListQuery(sessionStart = sessionStart))
        source.invalidate()

        val result = source.load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 40, placeholdersEnabled = false)
        )
        assertTrue(result is PagingSource.LoadResult.Invalid)
    }

    private suspend fun seed(count: Int) {
        database.feedDao().insertFeeds(listOf(FeedEntity(1L, "Feed", null, "https://example.com/feed")))
        database.articleRecordDao().insertArticles((1..count).map { article(it, feedId = 1L) })
    }

    private fun article(id: Int, feedId: Long, title: String = "Article $id") = ArticleEntity(
        id = id.toString(),
        title = title,
        author = null,
        url = "https://example.com/$id",
        publishedAt = Instant.ofEpochSecond(id.toLong()),
        content = "<p>$title body</p>",
        feedId = feedId,
        readingTime = 2,
        enclosures = emptyList(),
        status = ArticleStatus.UNREAD
    )
}

internal class ArticleListPagingSourceTestApplication : Application()
