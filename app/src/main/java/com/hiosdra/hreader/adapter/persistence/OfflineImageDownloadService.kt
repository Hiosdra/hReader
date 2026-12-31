package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleImagePriority
import com.hiosdra.hreader.adapter.persistence.room.entity.PendingArticleImage
import com.hiosdra.hreader.core.application.port.out.ArticleImageStore
import com.hiosdra.hreader.core.application.port.out.ImageDownloadOutcome
import com.hiosdra.hreader.core.application.port.out.OfflineImageStore
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import com.hiosdra.hreader.core.application.sync.SyncMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private const val PENDING_BATCH = 500
private const val EVICTION_BATCH = 20
private const val BYTES_PER_MEGABYTE = 1024L * 1024

internal class OfflineImageDownloadService(
    private val index: ArticleImageIndex,
    private val images: ArticleImageStore,
    private val preferences: SyncPreferences
) : OfflineImageStore {
    private val downloadMutex = Mutex()

    override suspend fun retryUnavailableImages() = index.retryUnavailableImages()

    override suspend fun downloadMissingImages(
        syncMode: SyncMode,
        onProgress: (done: Int, total: Int) -> Unit
    ) = downloadMutex.withLock {
        withContext(Dispatchers.IO) { DownloadRun(syncMode, onProgress).execute() }
    }

    private inner class DownloadRun(
        private val syncMode: SyncMode,
        private val onProgress: (done: Int, total: Int) -> Unit
    ) {
        private val attempted = HashSet<PendingArticleImage>()
        private val failed = mutableListOf<PendingArticleImage>()
        private var storedAny = false

        suspend fun execute() {
            if (!preferences.getImageDownloadEnabled()) return
            val total = index.countPendingImages()
            onProgress(0, total)
            while (true) {
                val pending = index.getPendingImages(PENDING_BATCH).filterNot(attempted::contains)
                if (pending.isEmpty() || !downloadAll(pending, total)) break
            }
            if (storedAny) index.recordFailedAttempts(failed)
        }

        private suspend fun downloadAll(pending: List<PendingArticleImage>, total: Int): Boolean {
            var next = 0
            while (next < pending.size) {
                val slots = availableSlots(pending[next].priority)
                if (slots == 0) return false
                val chunk = pending.subList(next, minOf(next + slots, pending.size))
                download(chunk)
                next += chunk.size
                onProgress(attempted.size.coerceAtMost(total), total)
            }
            return true
        }

        private suspend fun download(chunk: List<PendingArticleImage>) {
            val outcomes = coroutineScope {
                chunk.map { image ->
                    async { image to images.downloadAndStoreImage(image.entryId, image.originalUrl) }
                }.awaitAll()
            }
            attempted += chunk
            outcomes.forEach { (image, outcome) ->
                when (outcome) {
                    ImageDownloadOutcome.STORED -> storedAny = true
                    ImageDownloadOutcome.UNAVAILABLE -> index.markUnavailable(image)
                    ImageDownloadOutcome.FAILED -> failed += image
                    ImageDownloadOutcome.SKIPPED -> Unit
                }
            }
        }

        private suspend fun availableSlots(candidate: ArticleImagePriority): Int {
            val budgetBytes = preferences.getImageCacheBudgetMegabytes() * BYTES_PER_MEGABYTE
            if (budgetBytes <= 0) return syncMode.maxConcurrentArticleImages
            val freeBytes = makeRoomForOneImage(budgetBytes - index.getTotalImageBytes(), candidate)
            return (freeBytes / MAX_ARTICLE_IMAGE_BYTES)
                .coerceIn(0L, syncMode.maxConcurrentArticleImages.toLong())
                .toInt()
        }

        private suspend fun makeRoomForOneImage(initialFreeBytes: Long, candidate: ArticleImagePriority): Long {
            var freeBytes = initialFreeBytes
            while (freeBytes < MAX_ARTICLE_IMAGE_BYTES) {
                val victims = index.getLeastNeededImages(EVICTION_BATCH)
                if (victims.isEmpty()) return freeBytes
                for (victim in victims) {
                    if (freeBytes >= MAX_ARTICLE_IMAGE_BYTES) break
                    if (victim.priority >= candidate) return freeBytes
                    File(victim.localFilePath).delete()
                    index.deleteByIds(listOf(victim.id))
                    freeBytes += victim.fileSize ?: 0L
                }
            }
            return freeBytes
        }
    }
}
