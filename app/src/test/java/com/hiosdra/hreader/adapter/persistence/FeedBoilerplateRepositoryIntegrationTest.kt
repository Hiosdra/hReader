package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleContent
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.domain.model.ArticleContentSource
import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = FeedBoilerplateRepositoryIntegrationTestApplication::class, sdk = [35])
class FeedBoilerplateRepositoryIntegrationTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val repository = FeedBoilerplateRepository(database.feedBoilerplateDao())

    @Test
    fun clearingLearnedTextReleasesPreviouslyUsedFeedIds() = runBlocking {
        seed(feedId = 1L, count = 6)
        repository.forFeed(1L)
        assertTrue(repository.cachedForFeed(1L) != null)
        repository.clear()
        assertEquals(null, repository.cachedForFeed(1L))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `large unread inbox refreshes previews and opens the selected article in a bounded window`() = runBlocking {
        seed(1L, 381, numericIds = true)
        seed(2L, 719, numericIds = true)
        repository.relearn(mapOf(1L to listOf("10021"), 2L to (20000..20718).map { it.toString() }))

        val queries = ArticleQueryRepository(database.articleQueryDao(), database.feedDao())
        val all = queries.listWindow(ArticleListQuery(), 20250L, 50)
        assertEquals(1100, all.totalCount)
        assertEquals(101, all.ids.size)
        assertEquals(20250L, all.ids[all.currentIndex])
        val feed = queries.listWindow(ArticleListQuery(feedId = 1L), 10021L, 50)
        assertEquals(381, feed.totalCount)
        assertEquals(21, feed.currentIndex)
        assertEquals(10021L, feed.ids[feed.currentIndex])
        assertEquals(feed.ids, queries.getArticlesByIds(feed.ids).first().map { it.id })
        val probes = listOf("10000", "10021", "10380", "20000", "20718")
        val previews = database.articleRecordDao().getArticlesImmediate(probes).associate { it.id to it.preview }
        for (id in probes) assertEquals("Story ${id.toInt() % 10000}", previews[id])
    }

    @Test
    fun `relearning rewrites previews without the feed boilerplate`() = runBlocking {
        seed(feedId = 1L, count = 6)

        repository.relearn(mapOf(1L to listOf("1-0")))

        val previews = database.articleRecordDao()
            .getArticlesImmediate((0 until 6).map { "1-$it" })
            .associate { it.id to it.preview }
        assertEquals("Story 0", previews["1-0"])
        assertTrue(previews.values.all { it?.startsWith("Story") == true })
    }

    @Test
    fun `the learned boilerplate belongs to its own feed`() = runBlocking {
        seed(feedId = 1L, count = 6)
        seed(feedId = 2L, count = 2)

        assertEquals(2, repository.forFeed(1L).fingerprints.size)
        assertTrue(repository.forFeed(2L).isEmpty)
    }

    @Test
    fun `small feeds keep their previews`() = runBlocking {
        seed(feedId = 2L, count = 2)

        repository.relearn(mapOf(2L to listOf("2-0")))

        val preview = database.articleRecordDao().getArticlesImmediate(listOf("2-0")).single().preview
        assertTrue(preview!!.startsWith("Follow Example Tech"))
    }

    @Test
    fun `prepared stored article learns and strips feed boilerplate after a cold restart`() = runBlocking {
        seed(feedId = 1L, count = 6, numericIds = true)
        val freshBoilerplate = FeedBoilerplateRepository(database.feedBoilerplateDao())
        val preparation = ArticleContentPreparationService(
            embeddedMediaLabel = { "Open media" },
            articleRecordDao = database.articleRecordDao(),
            boilerplate = freshBoilerplate
        )
        val stored = ArticleContent(
            entryId = 10000L,
            content = "<p>Follow Example Tech on Google</p><p>Story 0</p><p>Subscribe to our newsletter</p>",
            fetchedAt = Instant.parse("2026-12-01T00:00:00Z"),
            url = "https://example.com/1/0",
            source = ArticleContentSource.FULL,
            isPrepared = true,
            imageUrls = "\u0000"
        )

        val prepared = preparation.prepareStored(10000L, stored)

        assertFalse(prepared.html.contains("Follow Example Tech"))
        assertFalse(prepared.html.contains("Subscribe to our newsletter"))
        assertTrue(prepared.html.contains("Story 0"))
    }

    private suspend fun seed(feedId: Long, count: Int, numericIds: Boolean = false) {
        database.feedDao().insertFeeds(
            listOf(FeedEntity(feedId, "Feed $feedId", "https://example.com", "https://example.com/$feedId.xml"))
        )
        database.articleRecordDao().insertArticles(
            List(count) { index ->
                val content = "<p>Follow Example Tech on Google</p><p>Story $index</p><p>Subscribe to our newsletter</p>"
                ArticleEntity(
                    id = if (numericIds) (feedId * 10000 + index).toString() else "$feedId-$index",
                    title = "Story $index",
                    author = null,
                    url = "https://example.com/$feedId/$index",
                    publishedAt = Instant.parse("2026-12-01T00:00:00Z").plusSeconds(index.toLong()),
                    content = content,
                    preview = "Follow Example Tech on Google Story $index",
                    feedId = feedId,
                    readingTime = 1,
                    enclosures = emptyList(),
                    status = ArticleStatus.UNREAD
                )
            }
        )
    }
}

internal class FeedBoilerplateRepositoryIntegrationTestApplication : Application()
