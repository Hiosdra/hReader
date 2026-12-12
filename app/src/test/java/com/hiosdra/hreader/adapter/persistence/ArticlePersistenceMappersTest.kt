package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleListItem
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleReaderItem
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import com.hiosdra.hreader.core.domain.model.Enclosure
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.core.domain.model.Feed
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticlePersistenceMappersTest {

    @Test
    fun `sync keeps cleaned previews only while feed and body match`() {
        val feed = Feed(1L, "Feed", null, "https://example.com/feed")
        val entry = Entry(
            7L, "Title", null, "https://example.com/story", Instant.EPOCH,
            "<p>Promotion</p><p>Story</p>", feed = feed, readingTime = null
        )
        val local = entry.toEntity().copy(preview = "Story")
        assertEquals(local, entry.toEntity(local))
        assertEquals("Edited", entry.copy(content = "<p>Edited</p>").toEntity(local).preview)
        assertEquals("Promotion Story", entry.copy(feed = feed.copy(id = 2L)).toEntity(local).preview)
        assertEquals("Promotion Story", entry.toEntity(local.copy(preview = null)).preview)
    }

    @Test
    fun articleListProjectionMapsFeedAndFirstImage() {
        val entry = ArticleListItem(
            id = "42",
            title = "Title",
            author = "Author",
            url = "https://example.com/article",
            publishedAt = Instant.EPOCH,
            preview = "Preview",
            readingTime = 3,
            leadImageUrl = "https://example.com/image",
            status = null,
            backlogFetchedAt = Instant.EPOCH,
            feedId = 7L,
            feedTitle = null,
            feedSiteUrl = "https://example.com",
            feedUrl = null,
            feedAutoMarkRead = null,
            relatedStoryCount = 2
        ).toListEntry()

        assertEquals(42L, entry.id)
        assertEquals(2, entry.relatedStoryCount)
        assertEquals(ArticleStatus.UNREAD, entry.status)
        assertEquals("https://example.com/image", entry.imageUrl)
        assertEquals(7L, entry.feed.id)
        assertEquals("", entry.feed.title)
        assertEquals("", entry.feed.feedUrl)
        assertEquals("https://example.com", entry.feed.siteUrl)
        assertTrue(entry.isBacklog)
    }

    @Test
    fun readerProjectionMapsMetadataWithoutLoadingArticleContent() {
        val entry = ArticleReaderItem(
            id = "42",
            title = "Title",
            author = "Author",
            url = "https://example.com/article",
            publishedAt = Instant.EPOCH,
            preview = "Preview",
            readingTime = 3,
            enclosures = emptyList(),
            status = ArticleStatus.READ,
            backlogFetchedAt = null,
            feedId = 7L,
            feedTitle = "Feed",
            feedSiteUrl = null,
            feedUrl = "https://example.com/feed",
            feedAutoMarkRead = false
        ).toEntry()

        assertEquals(42L, entry.id)
        assertEquals("Preview", entry.preview)
        assertEquals(ArticleStatus.READ, entry.status)
        assertNull(entry.content)
        assertEquals("Feed", entry.feed.title)
        assertFalse(entry.feed.autoMarkRead)
        assertFalse(entry.isBacklog)
    }

    @Test
    fun entryMapperStoresDerivedPreviewAndFeedIdentity() {
        val feed = Feed(
            id = 7L,
            title = "Feed",
            siteUrl = "https://example.com",
            feedUrl = "https://example.com/feed"
        )
        val entry = Entry(
            id = 42L,
            title = "Title",
            author = null,
            url = "https://example.com/article",
            publishedAt = Instant.EPOCH,
            content = "<p>Hello <b>world</b></p>",
            feed = feed,
            readingTime = null
        ).toEntity()

        assertEquals("Hello world", entry.preview)
        assertEquals(7L, entry.feedId)
        assertEquals("https://example.com/article", entry.url)

        val feedEntity = feed.toArticleFeedEntity()
        assertEquals(feed.id, feedEntity.id)
        assertEquals(feed.title, feedEntity.title)
        assertEquals(feed.feedUrl, feedEntity.feedUrl)
    }

    @Test
    fun feedMapperPreservesAiOverviewPreloading() {
        val feed = FeedEntity(
            id = 7L,
            title = "Feed",
            siteUrl = "https://example.com",
            feedUrl = "https://example.com/feed",
            preloadAiOverview = true,
            autoMarkRead = false
        ).toArticleFeed()

        assertTrue(feed.preloadAiOverview)
        assertFalse(feed.autoMarkRead)
        assertTrue(feed.copy().toArticleFeedEntity().preloadAiOverview)
        assertFalse(feed.toArticleFeedEntity().autoMarkRead)
    }
}
