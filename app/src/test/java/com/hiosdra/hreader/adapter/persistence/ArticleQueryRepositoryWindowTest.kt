package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.application.port.out.ListDirection
import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleQueryRepositoryWindowTestApplication::class, sdk = [35])
class ArticleQueryRepositoryWindowTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val repository = ArticleQueryRepository(database.articleQueryDao(), database.feedDao())
    private val query = ArticleListQuery(sessionStart = Instant.parse("2026-08-22T00:00:00Z"))

    @After
    fun tearDown() = database.close()

    @Test
    fun `window stays bounded around the selected article`() = runBlocking {
        seed((1L..200L).map { article(it) })

        val window = repository.listWindow(query, articleId = 100L, radius = 20)

        assertEquals((80L..120L).toList(), window.ids)
        assertEquals(200, window.totalCount)
        assertEquals(79, window.windowStartIndex)
        assertEquals(20, window.currentIndex)
    }

    @Test
    fun `an article missing from the device opens nothing instead of another article`() = runBlocking {
        seed((1L..5L).map { article(it) })

        assertTrue(repository.listWindow(query, articleId = 999L, radius = 20).ids.isEmpty())
    }

    @Test
    fun `an article hidden from the list still opens in its own place`() = runBlocking {
        seed((1L..5L).map { article(it, if (it == 3L) ArticleStatus.READ else ArticleStatus.UNREAD) })

        val window = repository.listWindow(query, articleId = 3L, radius = 20)

        assertEquals(3L, window.ids[window.currentIndex])
        assertEquals((1L..5L).toList(), window.ids)
        assertEquals(5, window.totalCount)
    }

    @Test
    fun `window and neighbours follow the search results`() = runBlocking {
        seed((1L..60L).map { article(it, title = if (it % 10 == 0L) "Rocket $it" else "Garden $it") })
        val search = query.withSearch("rocket")

        val window = repository.listWindow(search, articleId = 30L, radius = 2)

        assertEquals(listOf(10L, 20L, 30L, 40L, 50L), window.ids)
        assertEquals(6, window.totalCount)
        assertEquals(listOf(60L), repository.listNeighbours(search, 50L, ListDirection.AFTER, 5))
        assertEquals(listOf(10L, 20L), repository.listNeighbours(search, 30L, ListDirection.BEFORE, 5))
    }

    private suspend fun seed(articles: List<ArticleEntity>) {
        database.feedDao().insertFeeds(listOf(FeedEntity(1L, "Feed", null, "https://example.com/feed")))
        database.articleRecordDao().insertArticles(articles)
    }

    private fun article(
        id: Long,
        status: ArticleStatus = ArticleStatus.UNREAD,
        title: String = "Article $id"
    ) = ArticleEntity(
        id = id.toString(),
        title = title,
        author = null,
        url = "https://example.com/$id",
        publishedAt = Instant.ofEpochSecond(id),
        content = null,
        feedId = 1L,
        readingTime = null,
        enclosures = emptyList(),
        status = status
    )
}

internal class ArticleQueryRepositoryWindowTestApplication : Application()
