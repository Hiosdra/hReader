package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleContentDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleRecordDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleContent
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.ArticleContentRepository
import com.hiosdra.hreader.core.application.port.out.ArticleImageStore
import com.hiosdra.hreader.core.application.port.out.CredibilityStore
import com.hiosdra.hreader.core.domain.model.Enclosure
import com.hiosdra.hreader.core.domain.model.ArticleContentDelivery
import com.hiosdra.hreader.core.domain.model.ArticleContentSource
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.core.application.sync.SyncMode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

@RunWith(JUnit4::class)
class ArticleContentRepositoryTest {

    private val entryId = 7L
    private val articleUrl = "https://example.com/posts/one"

    private val backend = mockk<FeedBackend>()
    private val articleContentDao = mockk<ArticleContentDao>(relaxed = true)
    private val articleDao = mockk<ArticleRecordDao>(relaxed = true)
    private val articleImageStore = mockk<ArticleImageStore>(relaxed = true)
    private val credibilityStore = mockk<CredibilityStore>(relaxed = true)
    private var prefersFeedContent = false
    private val contentReader =
        ArticleContentReader(backend, articleContentDao, articleDao) { prefersFeedContent }
    private val contentPreparation = ArticleContentPreparationService(
        { "Open embedded media" },
        articleDao,
        FeedBoilerplateSource.None
    )
    private val imageDownloads = ArticleImageDownloadCoordinator(
        articleImageStore,
        CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    )
    private val contentService = ArticleContentService(
        reader = contentReader,
        preparation = contentPreparation,
        articleContentDao = articleContentDao,
        articleRecordDao = articleDao,
        articleImageStore = articleImageStore,
        credibilityStore = credibilityStore,
        imageDownloads = imageDownloads
    )
    private val prefetchService = ArticleContentPrefetchService(
        contentService = contentService,
        articleContentDao = articleContentDao,
        imageDownloads = imageDownloads
    )

    private val repository = ArticleContentRepository(
        contentService = contentService,
        prefetchService = prefetchService,
        articleContentDao = articleContentDao
    )

    private fun article(
        content: String? = "<p>What the feed carried</p>",
        fullContent: String? = null,
        preview: String? = null,
        enclosures: List<Enclosure> = emptyList()
    ) = ArticleEntity(
        id = entryId.toString(),
        title = "An article",
        author = null,
        url = articleUrl,
        publishedAt = Instant.EPOCH,
        content = content,
        fullContent = fullContent,
        preview = preview,
        feedId = 1L,
        readingTime = null,
        enclosures = enclosures
    )

    private fun storedContent(
        content: String,
        isPrepared: Boolean,
        leadImageUrl: String? = null,
        source: ArticleContentSource = ArticleContentSource.FULL,
        imageUrls: String = "\u0000"
    ) =
        ArticleContent(
            entryId = entryId,
            content = content,
            fetchedAt = Instant.EPOCH,
            url = articleUrl,
            source = source,
            isPrepared = isPrepared,
            leadImageUrl = leadImageUrl,
            imageUrls = imageUrls
        )

    @Test
    fun `a feed that carries the best content is shown without fetching the page`() = runBlocking {
        prefersFeedContent = true
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article(fullContent = "<p>The page</p>"))

        val text = repository.getArticleContent(entryId, articleUrl)

        assertTrue(text.html.contains("What the feed carried"))
        assertEquals(ArticleContentSource.FULL, text.source)
        coVerify(exactly = 0) { backend.fetchFullContent(any(), any()) }
        coVerify(exactly = 0) { articleDao.setFullContent(any(), any()) }
    }

    @Test
    fun `an empty feed entry still falls back to the page`() = runBlocking {
        prefersFeedContent = true
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article(content = ""))
        coEvery { backend.fetchFullContent(entryId, articleUrl) } returns "<p>The page</p>"

        assertTrue(repository.getArticleContent(entryId, articleUrl).html.contains("The page"))
    }

    @Test
    fun `a fetched article is stored ready to read`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery { backend.fetchFullContent(entryId, articleUrl) } returns """<p>Text</p><img src="/media/photo.jpg">"""
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article())
        val stored = slot<ArticleContent>()

        val text = repository.getArticleContent(entryId, articleUrl)

        coVerify { articleContentDao.insertArticleContent(capture(stored)) }
        assertTrue(stored.captured.isPrepared)
        assertEquals(ArticleContentSource.FULL, stored.captured.source)
        assertTrue(stored.captured.content.contains("https://example.com/media/photo.jpg"))
        assertEquals(stored.captured.content, text.html)
        assertEquals(ArticleContentSource.FULL, text.source)
        assertEquals(articleUrl, text.sourceUrl)
        assertEquals(stored.captured.fetchedAt, text.fetchedAt)
        assertEquals(ArticleContentDelivery.NETWORK, text.delivery)
    }

    @Test
    fun `the pictures a fetched article references are downloaded under the address it renders`() =
        runBlocking {
            coEvery { articleContentDao.getArticleContent(entryId) } returns null
            coEvery { backend.fetchFullContent(entryId, articleUrl) } returns """<img src="/media/photo.jpg">"""
            coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article())

            contentService.getArticleContent(
                entryId,
                articleUrl,
                allowNetwork = true,
                downloadAllImages = true
            )

            coVerify {
                articleImageStore.downloadAndStoreImage(
                    entryId,
                    "https://example.com/media/photo.jpg"
                )
            }
        }

    @Test
    fun `the enclosure leads an article whose body does not carry it`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery { backend.fetchFullContent(entryId, articleUrl) } returns "<p>Text with no pictures</p>"
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(
            article(enclosures = listOf(Enclosure("https://example.com/photo.jpg", "image/jpeg")))
        )

        val text = repository.getArticleContent(entryId, articleUrl)

        assertEquals("https://example.com/photo.jpg", text.leadImageUrl)
    }

    @Test
    fun `an article whose body opens with the enclosure has nothing to show above it`() =
        runBlocking {
            coEvery { articleContentDao.getArticleContent(entryId) } returns null
            coEvery { backend.fetchFullContent(entryId, articleUrl) } returns
                """<img src="https://example.com/photo.jpg"><p>Text</p>"""
            coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(
                article(enclosures = listOf(Enclosure("https://example.com/photo.jpg", "image/jpeg")))
            )

            val text = repository.getArticleContent(entryId, articleUrl)

            assertNull(text.leadImageUrl)
        }

    @Test
    fun `an article already stored ready to read is handed over untouched`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns
            storedContent("<p>Prepared</p>", isPrepared = true, leadImageUrl = "https://example.com/photo.jpg")

        val text = repository.getArticleContent(entryId, articleUrl)

        assertEquals("<p>Prepared</p>", text.html)
        assertEquals("https://example.com/photo.jpg", text.leadImageUrl)
        assertEquals(Instant.EPOCH, text.fetchedAt)
        assertEquals(articleUrl, text.sourceUrl)
        assertEquals(ArticleContentDelivery.LOCAL_STORAGE, text.delivery)
        coVerify(exactly = 0) { articleContentDao.insertArticleContent(any()) }
        coVerify(exactly = 0) { backend.fetchFullContent(any(), any()) }
    }

    @Test
    fun `a prepared row from an older version loses its duplicate title`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns
            storedContent(
                "<h1>An article</h1><p>Prepared</p>",
                isPrepared = true,
                leadImageUrl = "https://example.com/photo.jpg"
            )
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article())

        val text = repository.getArticleContent(entryId, articleUrl)

        assertFalse(text.html.contains("<h1>An article</h1>"))
        assertTrue(text.html.contains("Prepared"))
    }

    @Test
    fun `article text returns while image download is still waiting`() = runBlocking {
        val downloadStarted = CompletableDeferred<Unit>()
        val releaseDownload = CompletableDeferred<Unit>()
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery { backend.fetchFullContent(entryId, articleUrl) } returns
            """<p>Text</p><img src="/media/photo.jpg">"""
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article())
        coEvery { articleImageStore.downloadAndStoreImage(entryId, any()) } coAnswers {
            downloadStarted.complete(Unit)
            releaseDownload.await()
        }

        val text = contentService.getArticleContent(
            entryId,
            articleUrl,
            allowNetwork = true,
            downloadAllImages = true
        )

        assertTrue(downloadStarted.isCompleted)
        assertFalse(releaseDownload.isCompleted)
        assertTrue(text.html.contains("Text"))
        releaseDownload.complete(Unit)
        Unit
    }

    @Test
    fun `an article stored before this was prepared here is prepared and written back`() =
        runBlocking {
            coEvery { articleContentDao.getArticleContent(entryId) } returns
                storedContent("""<img src="/media/photo.jpg">""", isPrepared = false)
            coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article())
            val written = slot<ArticleContent>()

            val text = contentService.getArticleContent(
                entryId,
                articleUrl,
                allowNetwork = true,
                downloadAllImages = true
            )

            coVerify { articleContentDao.insertArticleContent(capture(written)) }
            assertTrue(written.captured.isPrepared)
            assertTrue(written.captured.content.contains("https://example.com/media/photo.jpg"))
            assertEquals(written.captured.content, text.html)
            coVerify {
                articleImageStore.downloadAndStoreImage(
                    entryId,
                    "https://example.com/media/photo.jpg"
                )
            }
            coVerify(exactly = 0) { backend.fetchFullContent(any(), any()) }
        }

    @Test
    fun `an article the backend cannot serve falls back to what the feed carried`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery { backend.fetchFullContent(entryId, articleUrl) } returns null
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article(content = "<p>Summary</p>"))

        val text = repository.getArticleContent(entryId, articleUrl)

        assertTrue(text.html.contains("Summary"))
        assertEquals(ArticleContentSource.FEED_FALLBACK, text.source)
        assertEquals(ArticleContentDelivery.LOCAL_STORAGE, text.delivery)
    }

    @Test
    fun `a cached full body is used when the prepared content row is missing`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery { backend.fetchFullContent(entryId, articleUrl) } returns null
        coEvery {
            articleDao.getArticlesImmediate(any())
        } returns listOf(article(content = null, fullContent = "<p>Cached full body</p>"))

        val text = repository.getArticleContent(entryId, articleUrl)

        assertTrue(text.html.contains("Cached full body"))
        assertEquals(ArticleContentSource.FULL, text.source)
    }

    @Test
    fun `the stored preview is used when article bodies are unavailable`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery { backend.fetchFullContent(entryId, articleUrl) } returns null
        coEvery {
            articleDao.getArticlesImmediate(any())
        } returns listOf(article(content = null, preview = "Only the downloaded preview"))

        val text = repository.getArticleContent(entryId, articleUrl)

        assertTrue(text.html.contains("Only the downloaded preview"))
        assertEquals(ArticleContentSource.FEED_FALLBACK, text.source)
    }

    @Test
    fun `a blank prepared row does not hide the feed fallback`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns
            storedContent("  ", isPrepared = true)
        coEvery { backend.fetchFullContent(entryId, articleUrl) } returns null
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article())

        val text = repository.getArticleContent(entryId, articleUrl)

        assertTrue(text.html.contains("What the feed carried"))
        assertEquals(ArticleContentSource.FEED_FALLBACK, text.source)
    }

    @Test
    fun `a cached feed fallback upgrades when the backend later serves the full text`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns
            storedContent("<p>Summary</p>", isPrepared = true, source = ArticleContentSource.FEED_FALLBACK)
        coEvery { backend.fetchFullContent(entryId, articleUrl) } returns "<p>Full text</p>"
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article())

        val text = repository.getArticleContent(entryId, articleUrl)

        assertEquals(ArticleContentSource.FULL, text.source)
        assertTrue(text.html.contains("Full text"))
    }

    @Test
    fun `offline content lookup does not call the backend when only the feed body is available`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article())

        val text = repository.getArticleContent(entryId, articleUrl, allowNetwork = false)

        assertEquals(ArticleContentSource.FEED_FALLBACK, text.source)
        assertEquals(ArticleContentDelivery.LOCAL_STORAGE, text.delivery)
        coVerify(exactly = 0) { backend.fetchFullContent(any(), any()) }
    }

    @Test
    fun `offline content lookup uses the preview when the feed body is absent`() = runBlocking {
        coEvery { articleContentDao.getArticleContent(entryId) } returns null
        coEvery {
            articleDao.getArticlesImmediate(any())
        } returns listOf(article(content = null, preview = "Downloaded before going offline"))

        val text = repository.getArticleContent(entryId, articleUrl, allowNetwork = false)

        assertTrue(text.html.contains("Downloaded before going offline"))
        assertEquals(ArticleContentSource.FEED_FALLBACK, text.source)
        coVerify(exactly = 0) { backend.fetchFullContent(any(), any()) }
    }

    @Test
    fun `full offline preparation skips content already marked complete`() = runBlocking {
        val secondEntryId = 8L
        coEvery {
            articleContentDao.getFullyImagePreparedEntryIds(
                listOf(entryId, secondEntryId),
                ArticleContentSource.FULL
            )
        } returns listOf(entryId)

        val missing = repository.entriesMissingFullOfflinePreparation(
            listOf(
                entryId to articleUrl,
                secondEntryId to "https://example.com/posts/two"
            )
        )

        assertEquals(
            listOf(secondEntryId to "https://example.com/posts/two"),
            missing
        )
    }

    @Test
    fun `safe prefetch keeps at most eight article downloads in flight`() = runBlocking {
        assertEquals(
            SyncMode.SAFE.maxConcurrentArticleContent,
            maxPrefetchConcurrency(SyncMode.SAFE, SyncMode.SAFE.maxConcurrentArticleContent + 1)
        )
    }

    @Test
    fun `fast prefetch allows one hundred article downloads in flight`() = runBlocking {
        assertEquals(
            SyncMode.FAST.maxConcurrentArticleContent,
            maxPrefetchConcurrency(SyncMode.FAST, SyncMode.FAST.maxConcurrentArticleContent + 1)
        )
    }

    @Test
    fun `fast enclosure image prefetch keeps its separate limit`() = runBlocking {
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        val started = AtomicInteger()
        val release = CompletableDeferred<Unit>()
        val expectedStarted = SyncMode.FAST.maxConcurrentArticleImages
        val expectedBatchStarted = CompletableDeferred<Unit>()

        coEvery { articleImageStore.downloadAndStoreImage(any(), any()) } coAnswers {
            val current = active.incrementAndGet()
            maximum.getAndUpdate { previous -> maxOf(previous, current) }
            if (started.incrementAndGet() == expectedStarted) expectedBatchStarted.complete(Unit)
            try {
                release.await()
            } finally {
                active.decrementAndGet()
            }
        }

        val entries = (1..expectedStarted + 1).map { id ->
            id.toLong() to listOf("https://example.com/images/$id.jpg")
        }
        val download = async {
            repository.downloadEnclosureImages(entries, SyncMode.FAST)
        }
        withTimeout(10_000) { expectedBatchStarted.await() }
        release.complete(Unit)
        download.await()

        assertEquals(expectedStarted, maximum.get())
    }

    private suspend fun maxPrefetchConcurrency(mode: SyncMode, entryCount: Int): Int = coroutineScope {
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        val started = AtomicInteger()
        val release = CompletableDeferred<Unit>()
        val expectedStarted = mode.maxConcurrentArticleContent.coerceAtMost(entryCount)
        val expectedBatchStarted = CompletableDeferred<Unit>()

        coEvery { articleContentDao.getArticleContent(any()) } returns null
        coEvery { articleDao.getArticlesImmediate(any()) } returns emptyList()
        coEvery { backend.fetchFullContent(any(), any()) } coAnswers {
            val current = active.incrementAndGet()
            maximum.getAndUpdate { previous -> maxOf(previous, current) }
            if (started.incrementAndGet() == expectedStarted) expectedBatchStarted.complete(Unit)
            try {
                release.await()
                "<p>Text</p>"
            } finally {
                active.decrementAndGet()
            }
        }

        val entries = (1..entryCount).map { id ->
            id.toLong() to "https://example.com/posts/$id"
        }
        val prefetch = async {
            repository.prefetchArticleContent(
                entries = entries,
                limit = null,
                syncMode = mode
            )
        }
        withTimeout(10_000) { expectedBatchStarted.await() }
        release.complete(Unit)
        prefetch.await()
        maximum.get()
    }

    private val comic = """<img src="https://example.com/comic.png" title="We never had to learn it."/>"""
    private val comicPage = "<ul>" + (1..12).joinToString("") {
        "<li><a href=\"https://example.com/$it\">Archive page $it</a></li>"
    } + "</ul><img src=\"https://example.com/comic.png\"/>"

    @Test
    fun `comic from the feed replaces a page made of navigation`() = runBlocking {
        coEvery { backend.fetchFullContent(entryId, any()) } returns comicPage
        coEvery { articleDao.getArticlesImmediate(any()) } returns listOf(article(content = comic))
        coEvery { articleContentDao.getArticleContent(entryId) } returns null

        val result = repository.getArticleContent(entryId, articleUrl)

        assertEquals(ArticleContentSource.FULL, result.source)
        assertTrue(result.html.contains("We never had to learn it."))
        assertFalse(result.html.contains("Archive page"))
    }

    @Test
    fun `already stored navigation page is repaired without the network`() = runBlocking {
        coEvery { articleDao.getArticlesImmediate(any()) } returns
            listOf(article(content = comic, fullContent = comicPage))
        coEvery { articleContentDao.getArticleContent(entryId) } returns ArticleContent(
            entryId = entryId,
            content = comicPage,
            fetchedAt = Instant.EPOCH,
            url = articleUrl,
            source = ArticleContentSource.FULL
        )

        val result = repository.getArticleContent(entryId, articleUrl)

        assertTrue(result.html.contains("We never had to learn it."))
        assertFalse(result.html.contains("Archive page"))
        coVerify(exactly = 0) { backend.fetchFullContent(any(), any()) }
    }
}
