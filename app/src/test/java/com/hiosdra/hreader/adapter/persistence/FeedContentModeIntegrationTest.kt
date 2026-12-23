package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleContent
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.core.domain.model.Feed
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class FeedContentModeIntegrationTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val backend = mockk<FeedBackend>(relaxed = true)
    private val advisor = FeedContentAdvisor(database.feedDao(), database.articleRecordDao())
    private val repository = FeedRepository(
        backend,
        database.feedDao(),
        database.articleStatsDao(),
        database.articleRecordDao(),
        database.articleContentDao(),
        advisor,
        database
    )

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `choosing full pages turns on the crawler and drops prepared content`() = runBlocking {
        serverHas(FeedContentMode.AUTOMATIC)
        seedArticles(feedText = "Teaser", pageText = LONG_TEXT)

        repository.setContentMode(FEED_ID, FeedContentMode.FULL_ARTICLE)

        coVerify(exactly = 1) { backend.setFullContentFetching(FEED_ID, true) }
        assertEquals(FeedContentMode.FULL_ARTICLE, storedMode())
        assertEquals(0, database.articleContentDao().countContent())
        assertEquals(FeedContentMode.FULL_ARTICLE, repository.assessContent(FEED_ID)?.recommendedMode)
    }

    @Test
    fun `choosing the feed survives a refresh and needs no server change`() = runBlocking {
        serverHas(FeedContentMode.AUTOMATIC)

        repository.setContentMode(FEED_ID, FeedContentMode.FEED_ONLY)
        repository.refreshFeeds()

        coVerify(exactly = 0) { backend.setFullContentFetching(any(), any()) }
        assertEquals(FeedContentMode.FEED_ONLY, storedMode())
        assertTrue(advisor.prefersFeedContent(FEED_ID))
    }

    @Test
    fun `a failed server change keeps the previous mode`() = runBlocking {
        serverHas(FeedContentMode.AUTOMATIC)
        coEvery { backend.setFullContentFetching(any(), any()) } throws IOException("offline")

        assertTrue(runCatching { repository.setContentMode(FEED_ID, FeedContentMode.FULL_ARTICLE) }.isFailure)

        assertEquals(FeedContentMode.AUTOMATIC, storedMode())
    }

    @Test
    fun `a change made in Miniflux is picked up`() = runBlocking {
        serverHas(FeedContentMode.AUTOMATIC)
        serverHas(FeedContentMode.FULL_ARTICLE)

        assertEquals(FeedContentMode.FULL_ARTICLE, storedMode())
        assertNotNull(database.feedDao().getFeedById(FEED_ID)?.crawlerChangedAt)
    }

    @Test
    fun `an outdated server answer cannot undo a recent choice`() {
        val now = Instant.now()
        val chosen = feed(FeedContentMode.FEED_ONLY).toArticleFeedEntity().copy(crawlerChangedAt = now)
        val outdated = feed(FeedContentMode.FULL_ARTICLE).toArticleFeedEntity()

        assertEquals(FeedContentMode.FEED_ONLY, outdated.withLocalSettings(chosen, now).contentMode)
        assertEquals(
            FeedContentMode.FULL_ARTICLE,
            outdated.withLocalSettings(chosen, now.plus(Duration.ofHours(1))).contentMode
        )
    }

    @Test
    fun `automatic mode uses a complete feed and full pages for teasers`() = runBlocking {
        serverHas(FeedContentMode.AUTOMATIC)
        seedArticles(feedText = LONG_TEXT, pageText = LONG_TEXT)
        assertTrue(FeedContentAdvisor(database.feedDao(), database.articleRecordDao()).prefersFeedContent(FEED_ID))

        seedArticles(feedText = "Teaser", pageText = LONG_TEXT)
        assertFalse(FeedContentAdvisor(database.feedDao(), database.articleRecordDao()).prefersFeedContent(FEED_ID))
    }

    @Test
    fun `pages crawled by Miniflux are never mistaken for feed content`() = runBlocking {
        serverHas(FeedContentMode.FULL_ARTICLE)
        seedArticles(feedText = LONG_TEXT, pageText = LONG_TEXT)
        assertNull(repository.assessContent(FEED_ID))

        repository.setContentMode(FEED_ID, FeedContentMode.AUTOMATIC)

        assertNull(repository.assessContent(FEED_ID))
        assertFalse(advisor.prefersFeedContent(FEED_ID))
    }

    @Test
    fun `a backend without the setting offers no modes`() = runBlocking {
        serverHas(null)

        repository.setContentMode(FEED_ID, FeedContentMode.FEED_ONLY)

        assertNull(storedMode())
        assertNull(repository.assessContent(FEED_ID))
    }

    private suspend fun serverHas(mode: FeedContentMode?) {
        coEvery { backend.getFeeds() } returns listOf(feed(mode))
        repository.refreshFeeds()
    }

    private suspend fun storedMode() = database.feedDao().getFeedById(FEED_ID)?.contentMode

    private suspend fun seedArticles(feedText: String, pageText: String) {
        val publishedAt = Instant.now().minus(Duration.ofDays(1))
        database.articleRecordDao().insertArticles(
            (1L..4L).map { id ->
                ArticleEntity(
                    id = id.toString(),
                    title = "Article $id",
                    author = null,
                    url = "https://example.com/$id",
                    publishedAt = publishedAt,
                    content = "<p>$feedText</p>",
                    fullContent = "<p>$pageText</p>",
                    feedId = FEED_ID,
                    readingTime = null,
                    enclosures = emptyList()
                )
            }
        )
        (1L..4L).forEach { id ->
            database.articleContentDao().insertArticleContent(
                ArticleContent(id, "<p>$pageText</p>", publishedAt, "https://example.com/$id")
            )
        }
    }

    private fun feed(mode: FeedContentMode?) = Feed(
        id = FEED_ID,
        title = "Feed",
        siteUrl = null,
        feedUrl = "https://example.com/feed",
        contentMode = mode
    )

    private companion object {
        const val FEED_ID = 7L
        val LONG_TEXT = "A complete sentence of the article. ".repeat(50)
    }
}
