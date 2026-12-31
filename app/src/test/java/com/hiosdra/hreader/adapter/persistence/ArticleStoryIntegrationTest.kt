package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.core.application.port.out.FakeSmartFeaturesPreferences
import android.app.Application
import androidx.paging.PagingSource
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleListItem
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.application.story.StoryLink
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleStoryIntegrationTestApplication::class, sdk = [35])
class ArticleStoryIntegrationTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val stories = StoryRepository(database.articleStoryDao())
    private val smartFeatures = FakeSmartFeaturesPreferences()
    private val mutations = ArticleMutationRepository(
        database.articleMutationDao(), database.articleStoryDao(), smartFeatures
    )

    @Test
    fun `disabled grouping ignores story links left over after restart`() = runBlocking {
        stories.replaceLinks(listOf(1L, 2L), listOf(StoryLink(1, 1, 0.9f), StoryLink(2, 1, 0.9f)))
        smartFeatures.setSmartFeaturesEnabled(false)

        mutations.updateReadStatus("1", ArticleStatus.READ)

        val statuses = database.articleRecordDao().getArticlesImmediate(listOf("1", "2")).associate { it.id to it.status }
        assertEquals(ArticleStatus.READ, statuses["1"])
        assertEquals(ArticleStatus.UNREAD, statuses["2"])
    }

    @Before
    fun seed() = runBlocking {
        database.feedDao().insertFeeds(
            listOf(
                FeedEntity(1L, "The Verge", null, "https://verge.example/feed"),
                FeedEntity(2L, "Android Authority", null, "https://authority.example/feed")
            )
        )
        database.articleRecordDao().insertArticles(
            listOf(article("1", feedId = 1L), article("2", feedId = 2L), article("3", feedId = 1L))
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `reading one article of a story marks the others read`() = runBlocking {
        stories.replaceLinks(listOf(1L, 2L, 3L), listOf(StoryLink(1, 1, 0.9f), StoryLink(2, 1, 0.9f)))

        mutations.updateReadStatus(listOf("1"), ArticleStatus.READ)

        val statuses = database.articleRecordDao().getArticlesImmediate(listOf("1", "2", "3"))
            .associate { it.id to it.status }
        assertEquals(ArticleStatus.READ, statuses["1"])
        assertEquals(ArticleStatus.READ, statuses["2"])
        assertEquals(ArticleStatus.UNREAD, statuses["3"])
    }

    @Test
    fun `marking an article unread leaves its story alone`() = runBlocking {
        stories.replaceLinks(listOf(1L, 2L), listOf(StoryLink(1, 1, 0.9f), StoryLink(2, 1, 0.9f)))

        mutations.updateReadStatus(listOf("1"), ArticleStatus.UNREAD)

        assertEquals(
            ArticleStatus.UNREAD,
            database.articleRecordDao().getArticlesImmediate(listOf("2")).single().status
        )
    }

    @Test
    fun `the article list counts other sources of the same story`() = runBlocking {
        stories.replaceLinks(listOf(1L, 2L), listOf(StoryLink(1, 1, 0.9f), StoryLink(2, 1, 0.9f)))

        val counts = listPage().associate { it.id to it.relatedStoryCount }

        assertEquals(mapOf("1" to 1, "2" to 1, "3" to 0), counts)
    }

    @Test
    fun `a story lists its articles with their sources and read state`() = runBlocking {
        stories.replaceLinks(listOf(1L, 2L), listOf(StoryLink(1, 1, 0.9f), StoryLink(2, 1, 0.9f)))
        database.articleMutationDao().updateStatusForIds(listOf("2"), ArticleStatus.READ, Instant.EPOCH)

        val story = stories.observeStoryArticles(1L).first()

        assertEquals(listOf(1L, 2L), story.map { it.id })
        assertEquals(listOf("The Verge", "Android Authority"), story.map { it.feedTitle })
        assertEquals(listOf(false, true), story.map { it.isRead })
        assertTrue(stories.observeStoryArticles(3L).first().isEmpty())
    }

    @Test
    fun `counts match the articles that can still be opened`() = runBlocking {
        stories.replaceLinks(
            listOf(1L, 2L, 99L),
            listOf(StoryLink(1, 1, 0.9f), StoryLink(2, 1, 0.9f), StoryLink(99, 1, 0.9f))
        )

        val readerCount = database.articleQueryDao().getArticlesWithFeedByIds(listOf("1")).first().single()

        assertEquals(1, listPage().single { it.id == "1" }.relatedStoryCount)
        assertEquals(1, readerCount.toEntry().relatedStoryCount)
        assertEquals(2, stories.observeStoryArticles(1L).first().size)
    }

    @Test
    fun `embeddings round trip and orphans are removed with their article`() = runBlocking {
        stories.saveEmbeddings(mapOf(1L to floatArrayOf(0.5f, -0.25f)), "model", Instant.EPOCH)
        stories.replaceLinks(listOf(1L, 2L), listOf(StoryLink(1, 1, 0.9f), StoryLink(2, 1, 0.9f)))

        val stored = stories.embeddingsSince(Instant.EPOCH, "model").single()
        assertEquals(-0.25f, stored.vector[1])
        assertEquals("https://verge.example/feed", stored.feedUrl)

        database.articleRecordDao().deleteByIds(listOf("1"))
        stories.deleteOrphans()

        assertTrue(stories.embeddingsSince(Instant.EPOCH, "model").isEmpty())
        assertEquals(0, listPage().single { it.id == "2" }.relatedStoryCount)
    }

    @Test
    fun `articles without an embedding for the model are candidates`() = runBlocking {
        stories.saveEmbeddings(mapOf(1L to floatArrayOf(1f)), "model", Instant.EPOCH)

        val candidates = stories.articlesMissingEmbedding(Instant.EPOCH, "model", limit = 10)

        assertEquals(setOf(2L, 3L), candidates.map { it.entryId }.toSet())
    }

    private suspend fun listPage(): List<ArticleListItem> {
        val result = database.articleQueryDao()
            .pageAllArticles(includeRead = true, sessionStart = Instant.EPOCH)
            .load(PagingSource.LoadParams.Refresh(key = null, loadSize = 20, placeholdersEnabled = false))
        return (result as PagingSource.LoadResult.Page).data
    }

    private fun article(id: String, feedId: Long) = ArticleEntity(
        id = id,
        title = "Article $id",
        author = null,
        url = "https://example.com/$id",
        publishedAt = Instant.parse("2026-12-01T08:00:00Z"),
        content = "Body $id",
        preview = "Body $id",
        feedId = feedId,
        readingTime = 1,
        enclosures = emptyList(),
        status = ArticleStatus.UNREAD
    )
}

internal class ArticleStoryIntegrationTestApplication : Application()
