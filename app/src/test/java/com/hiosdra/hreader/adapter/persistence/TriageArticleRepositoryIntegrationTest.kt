package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.application.story.StoryLink
import com.hiosdra.hreader.core.application.triage.ArticleTriage
import com.hiosdra.hreader.core.application.triage.NoiseReason
import com.hiosdra.hreader.core.application.triage.TriageLabel
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = TriageArticleRepositoryIntegrationTestApplication::class, sdk = [35])
class TriageArticleRepositoryIntegrationTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val stories = StoryRepository(database.articleStoryDao())
    private val repository = TriageArticleRepository(database.articleTriageDao())
    private val since = Instant.parse("2026-12-01T00:00:00Z")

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
                article("1", feedId = 1L, publishedAt = "2026-12-02T08:00:00Z"),
                article("2", feedId = 2L, publishedAt = "2026-12-02T09:00:00Z", status = ArticleStatus.READ),
                article("3", feedId = 1L, publishedAt = "2026-12-03T08:00:00Z"),
                article("4", feedId = 1L, publishedAt = "2026-11-20T08:00:00Z")
            )
        )
        stories.replaceLinks(listOf(1L, 2L), listOf(StoryLink(1, 1, 0.9f), StoryLink(2, 1, 0.9f)))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `pending candidates are recent unread unlabeled articles with their story state`() = runBlocking {
        val candidates = repository.pendingCandidates(since, "model", limit = 10)

        assertEquals(listOf(3L, 1L), candidates.map { it.entryId })
        assertTrue(candidates.single { it.entryId == 1L }.storyAlreadyRead)
        assertFalse(candidates.single { it.entryId == 3L }.storyAlreadyRead)
        assertEquals("The Verge", candidates.first().feedTitle)
    }

    @Test
    fun `labeled articles are no longer pending and show up in the feed`() = runBlocking {
        repository.save(listOf(ArticleTriage(1L, TriageLabel.NOISE, NoiseReason.STORY_ALREADY_READ, null, since)))

        assertEquals(listOf(3L), repository.pendingCandidates(since, "model", limit = 10).map { it.entryId })
        val items = repository.observeFeed(1L).first().associateBy { it.entryId }
        assertEquals(setOf(1L, 3L, 4L), items.keys)
        assertEquals(TriageLabel.NOISE, items.getValue(1L).label)
        assertEquals(NoiseReason.STORY_ALREADY_READ, items.getValue(1L).noiseReason)
        assertNull(items.getValue(3L).label)
    }

    @Test
    fun `pending candidates can be narrowed to one feed`() = runBlocking {
        val candidates = repository.pendingCandidates(since, "model", limit = 10, feedUrl = "https://authority.example/feed")

        assertTrue(candidates.isEmpty())
    }

    @Test
    fun `labels of articles that left the cache are deleted`() = runBlocking {
        repository.save(listOf(ArticleTriage(99L, TriageLabel.VALUABLE, null, null, since)))

        repository.deleteOrphans()

        database.query("SELECT COUNT(*) FROM article_triage", null).use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
    }

    @Test
    fun `classified articles other than noise come back after the unlabeled ones`() = runBlocking {
        repository.save(listOf(ArticleTriage(3L, TriageLabel.VALUABLE, null, null, since)))

        val candidates = repository.pendingCandidates(since, "model", limit = 10)

        assertEquals(listOf(1L, 3L), candidates.map { it.entryId })
        assertEquals(TriageLabel.VALUABLE, candidates.last().currentLabel)
        assertNull(candidates.first().currentLabel)
    }

    @Test
    fun `kept articles are no longer candidates but stay marked in the feed`() = runBlocking {
        repository.save(listOf(ArticleTriage(3L, TriageLabel.VALUABLE, null, null, since, kept = true)))

        assertEquals(listOf(1L), repository.pendingCandidates(since, "model", limit = 10).map { it.entryId })
        assertTrue(repository.observeFeed(1L).first().single { it.entryId == 3L }.kept)
    }

    @Test
    fun `kept titles come from the triage rows of that feed, newest first`() = runBlocking {
        repository.save(
            listOf(
                ArticleTriage(1L, TriageLabel.VALUABLE, null, null, since, kept = true),
                ArticleTriage(3L, TriageLabel.VALUABLE, null, null, since.plusSeconds(60), kept = true),
                ArticleTriage(4L, TriageLabel.VALUABLE, null, null, since),
                ArticleTriage(2L, TriageLabel.VALUABLE, null, null, since, kept = true)
            )
        )

        assertEquals(listOf("Article 3", "Article 1"), repository.keptTitles("https://verge.example/feed", limit = 5))
    }

    @Test
    fun `classifier results never overwrite an explicit keep`() = runBlocking {
        repository.save(listOf(ArticleTriage(1L, TriageLabel.VALUABLE, null, null, since, kept = true)))

        repository.saveClassified(
            listOf(
                ArticleTriage(1L, TriageLabel.NOISE, NoiseReason.MODEL, null, since.plusSeconds(60)),
                ArticleTriage(3L, TriageLabel.NOISE, NoiseReason.MODEL, null, since.plusSeconds(60))
            )
        )

        val items = repository.observeFeed(1L).first().associateBy { it.entryId }
        assertEquals(TriageLabel.VALUABLE, items.getValue(1L).label)
        assertTrue(items.getValue(1L).kept)
        assertEquals(TriageLabel.NOISE, items.getValue(3L).label)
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

internal class TriageArticleRepositoryIntegrationTestApplication : Application()
