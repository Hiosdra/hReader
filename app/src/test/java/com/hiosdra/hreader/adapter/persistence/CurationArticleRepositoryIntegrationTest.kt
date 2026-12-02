package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.application.story.StoryLink
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.first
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
        database.articleMutationDao(),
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
    fun `titles of one day carry their story`() = runBlocking {
        val titles = repository.titlesPublishedBetween(
            Instant.parse("2026-12-01T00:00:00Z"),
            Instant.parse("2026-12-02T00:00:00Z"),
            limit = 10
        )

        assertEquals(listOf(2L to 1L, 1L to 1L), titles.map { it.entryId to it.storyId })
    }

    @Test
    fun `feed volumes count articles and the first publication in the window`() = runBlocking {
        val volumes = repository.feedVolumesSince(Instant.parse("2026-12-01T00:00:00Z")).associateBy { it.feedUrl }

        assertEquals(2, volumes.getValue("https://verge.example/feed").articleCount)
        assertEquals(Instant.parse("2026-12-01T08:00:00Z"), volumes.getValue("https://verge.example/feed").firstPublishedAt)
        assertEquals(1, volumes.getValue("https://authority.example/feed").articleCount)
    }

    @Test
    fun `marking read changes only the unread targets, not their story siblings`() = runBlocking {
        val changed = repository.markRead(listOf(1L, 4L))

        assertEquals(setOf(1L), changed)
        assertEquals(setOf(2L, 3L), repository.observeUnread(listOf(1L, 2L, 3L, 4L)).first())

        repository.markUnread(changed)

        assertEquals(setOf(1L, 2L, 3L), repository.observeUnread(listOf(1L, 2L, 3L, 4L)).first())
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
