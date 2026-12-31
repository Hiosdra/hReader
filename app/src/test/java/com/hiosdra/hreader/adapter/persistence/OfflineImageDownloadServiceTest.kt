package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import androidx.room.Room
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleImage
import com.hiosdra.hreader.core.application.port.out.ArticleImageStore
import com.hiosdra.hreader.core.application.port.out.ImageDownloadOutcome
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import com.hiosdra.hreader.core.application.sync.SyncMode
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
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

private const val MEGABYTE = 1024L * 1024

@RunWith(RobolectricTestRunner::class)
@Config(application = OfflineImageDownloadServiceTestApplication::class, sdk = [35])
class OfflineImageDownloadServiceTest {
    private val directory = Files.createTempDirectory("hreader-offline-images").toFile()
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val dao = database.articleImageDao()
    private val index = ArticleImageIndex(dao)
    private val preferences = mockk<SyncPreferences>(relaxed = true).also {
        every { it.getImageDownloadEnabled() } returns true
        every { it.getImageCacheBudgetMegabytes() } returns 500
    }
    private val images = ImageServer()
    private val service = OfflineImageDownloadService(index, images, preferences)

    @After
    fun tearDown() {
        database.close()
        directory.deleteRecursively()
    }

    @Test
    fun `every image is downloaded for unread articles first and never for discarded ones`() = runBlocking {
        article(1, ArticleStatus.UNREAD, "a", "b")
        article(2, ArticleStatus.UNREAD, "c")
        article(3, ArticleStatus.READ, "kept", keptOffline = true)
        article(4, ArticleStatus.READ, "discarded")
        val progress = mutableListOf<Pair<Int, Int>>()

        service.downloadMissingImages(SyncMode.SAFE) { done, total -> progress += done to total }

        assertEquals(setOf("c", "a", "b", "kept"), images.requested.toSet())
        assertEquals(4 to 4, progress.last())
        assertEquals(0, index.countPendingImages())
    }

    @Test
    fun `an unavailable image is counted apart and tried again only on request`() = runBlocking {
        article(1, ArticleStatus.UNREAD, "gone", "fine")
        images.outcomes["gone"] = ImageDownloadOutcome.UNAVAILABLE

        service.downloadMissingImages(SyncMode.SAFE)
        service.downloadMissingImages(SyncMode.SAFE)

        assertEquals(1, images.requested.count { it == "gone" })
        assertEquals(1, dao.observeOfflineExpectedImageCount().first())
        assertEquals(1, dao.observeOfflineUnavailableImageCount().first())

        service.retryUnavailableImages()
        service.downloadMissingImages(SyncMode.SAFE)
        assertEquals(2, images.requested.count { it == "gone" })
    }

    @Test
    fun `a failing image is given up after three runs that proved the network works`() = runBlocking {
        images.outcomes["broken"] = ImageDownloadOutcome.FAILED
        article(1, ArticleStatus.UNREAD, "broken")
        repeat(4) { service.downloadMissingImages(SyncMode.SAFE) }
        assertEquals(1, index.countPendingImages())

        for (id in 2L..4L) {
            article(id, ArticleStatus.UNREAD, "fine-$id")
            service.downloadMissingImages(SyncMode.SAFE)
        }
        assertEquals(0, index.countPendingImages())
        assertEquals(1, dao.observeOfflineUnavailableImageCount().first())
    }

    @Test
    fun `a full limit gives way to newer unread articles and then stays settled`() = runBlocking {
        every { preferences.getImageCacheBudgetMegabytes() } returns 6
        images.sizeBytes = 2 * MEGABYTE
        article(1, ArticleStatus.UNREAD, "oldest")
        article(2, ArticleStatus.UNREAD, "older")
        article(3, ArticleStatus.READ, "read", keptOffline = true)
        service.downloadMissingImages(SyncMode.SAFE)
        assertEquals(setOf("oldest", "older", "read"), storedUrls())

        article(10, ArticleStatus.UNREAD, "new-1")
        article(11, ArticleStatus.UNREAD, "new-2")
        service.downloadMissingImages(SyncMode.SAFE)

        assertEquals(setOf("older", "new-1", "new-2"), storedUrls())
        val requestsSoFar = images.requested.size
        service.downloadMissingImages(SyncMode.SAFE)
        assertEquals(requestsSoFar, images.requested.size)
        assertEquals(3, directory.listFiles().orEmpty().size)
    }

    @Test
    fun `the limit is reclaimed from read articles before unread ones`() = runBlocking {
        every { preferences.getImageCacheBudgetMegabytes() } returns 2
        images.sizeBytes = 2 * MEGABYTE
        article(1, ArticleStatus.UNREAD, "old-unread")
        article(9, ArticleStatus.READ, "new-read")
        images.downloadAndStoreImage(1, "old-unread")
        images.downloadAndStoreImage(9, "new-read")

        ArticleImageMaintenance(index, mockk(relaxed = true), preferences).enforceBudget()

        assertEquals(setOf("old-unread"), storedUrls())
    }

    @Test
    fun `clearing stored images leaves them out until they are asked for again`() = runBlocking {
        article(1, ArticleStatus.UNREAD, "a")
        service.downloadMissingImages(SyncMode.SAFE)

        index.clearStoredImages()
        service.downloadMissingImages(SyncMode.SAFE)
        assertTrue(storedUrls().isEmpty())
        assertEquals(1, dao.observeOfflineUnavailableImageCount().first())

        service.retryUnavailableImages()
        service.downloadMissingImages(SyncMode.SAFE)
        assertEquals(setOf("a"), storedUrls())
    }

    @Test
    fun `nothing is downloaded when images are turned off`() = runBlocking {
        every { preferences.getImageDownloadEnabled() } returns false
        article(1, ArticleStatus.UNREAD, "a")

        service.downloadMissingImages(SyncMode.SAFE)

        assertTrue(images.requested.isEmpty())
    }

    @Test
    fun `updating the expected images keeps what is known about the others`() = runBlocking {
        article(1, ArticleStatus.UNREAD, "gone", "replaced")
        images.outcomes["gone"] = ImageDownloadOutcome.UNAVAILABLE
        service.downloadMissingImages(SyncMode.SAFE)

        index.setExpectedImages(1, listOf("gone", "added"))

        assertEquals(setOf("gone", "added"), dao.getExpectedImageUrls(1).toSet())
        assertEquals(listOf("added"), index.getPendingImages(10).map { it.originalUrl })
        assertFalse("replaced" in dao.getExpectedImageUrls(1))
    }

    private suspend fun storedUrls(): Set<String> = dao.getAllImages().map { it.originalUrl }.toSet()

    private suspend fun article(
        id: Long,
        status: ArticleStatus,
        vararg imageUrls: String,
        keptOffline: Boolean = false
    ) {
        database.articleRecordDao().insertArticles(
            listOf(
                ArticleEntity(
                    id = id.toString(),
                    title = "Article $id",
                    author = null,
                    url = "https://example.com/$id",
                    publishedAt = Instant.EPOCH.plusSeconds(id),
                    content = null,
                    feedId = 1L,
                    readingTime = null,
                    enclosures = emptyList(),
                    status = status,
                    backlogFetchedAt = Instant.EPOCH.takeIf { keptOffline }
                )
            )
        )
        index.setExpectedImages(id, imageUrls.toList())
    }

    private inner class ImageServer : ArticleImageStore by mockk(relaxed = true) {
        val requested = CopyOnWriteArrayList<String>()
        val outcomes = mutableMapOf<String, ImageDownloadOutcome>()
        var sizeBytes = 1024L

        override suspend fun downloadAndStoreImage(entryId: Long, imageUrl: String): ImageDownloadOutcome {
            requested += imageUrl
            val outcome = outcomes[imageUrl] ?: ImageDownloadOutcome.STORED
            if (outcome == ImageDownloadOutcome.STORED) store(entryId, imageUrl)
            return outcome
        }

        private suspend fun store(entryId: Long, imageUrl: String) {
            val file = File(directory, "$entryId-$imageUrl").apply { writeText("image") }
            dao.insertArticleImage(
                ArticleImage(
                    id = file.name,
                    entryId = entryId,
                    originalUrl = imageUrl,
                    localFilePath = file.absolutePath,
                    mimeType = "image/png",
                    downloadedAt = Instant.now(),
                    fileSize = sizeBytes
                )
            )
        }
    }
}

internal class OfflineImageDownloadServiceTestApplication : Application()
