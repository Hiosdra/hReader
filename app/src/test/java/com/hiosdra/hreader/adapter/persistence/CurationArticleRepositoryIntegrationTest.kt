package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.application.story.StoryLink
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = CurationArticleRepositoryIntegrationTestApplication::class, sdk = [35])
class CurationArticleRepositoryIntegrationTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val stories = StoryRepository(database.articleStoryDao())
    private val repository = CurationArticleRepository(
        database.articleHistorySourceDao(),
        ArticleMutationRepository(database.articleMutationDao(), database.articleStoryDao())
    )

    @Before
    fun seed() = runBlocking {
        database.feedDao().insertFeeds(
            listOf(
                FeedEntity(1L, "The Verge", null, "https://verge.example/feed"),
                FeedEntity(2L, "Android Authority", null, "https://authority.example/feed")
            )
        )
        database.articleRecordDao().insertArticles(
            listOf(
                article("1", feedId = 1L, publishedAt = "2026-12-01T08:00:00Z"),
                article("2", feedId = 2L, publishedAt = "2026-12-01T09:00:00Z"),
                article("3", feedId = 1L, publishedAt = "2026-12-02T08:00:00Z"),
                article("4", feedId = 1L, publishedAt = "2026-11-30T08:00:00Z", status = ArticleStatus.READ)
            )
        )
        stories.replaceLinks(listOf(1L, 2L), listOf(StoryLink(1, 1, 0.9f), StoryLink(2, 1, 0.9f)))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `briefing candidates retain story links and exclude read articles`() = runBlocking {
        val rows = database.articleHistorySourceDao().briefCandidates(Instant.EPOCH, null, "model")

        assertEquals(listOf("3" to null, "2" to 1L, "1" to 1L), rows.map { it.id to it.storyId })
    }

    @Test
    fun `mute rules still mark matching unread titles in the selected feed`() = runBlocking {
        val feed = "https://verge.example/feed"
        assertEquals(0, repository.markMatchingUnreadAsRead(feed, listOf("article 2")))
        assertEquals(1, repository.markMatchingUnreadAsRead(feed, listOf("article 3")))
        assertEquals(0, repository.markMatchingUnreadAsRead(feed, listOf("article 3")))
        assertEquals(listOf("2", "1"), database.articleHistorySourceDao()
            .briefCandidates(Instant.EPOCH, null, "model").map { it.id })
    }

    private fun article(
        id: String,
        feedId: Long,
        publishedAt: String,
        status: ArticleStatus = ArticleStatus.UNREAD
    ) = ArticleEntity(
        id = id,
        title = "Article $id",
        author = null,
        url = "https://example.com/$id",
        publishedAt = Instant.parse(publishedAt),
        content = "Body $id",
        preview = "Body $id",
        feedId = feedId,
        readingTime = 1,
        enclosures = emptyList(),
        status = status
    )
}

internal class CurationArticleRepositoryIntegrationTestApplication : Application()
