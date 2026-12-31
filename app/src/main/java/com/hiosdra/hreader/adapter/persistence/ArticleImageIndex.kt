package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleImageDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleImage
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleImageFile
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleImageManifest
import com.hiosdra.hreader.adapter.persistence.room.entity.MAX_IMAGE_ATTEMPTS
import com.hiosdra.hreader.adapter.persistence.room.entity.PendingArticleImage
import com.hiosdra.hreader.adapter.persistence.room.entity.StoredArticleImage
import kotlinx.coroutines.flow.Flow

private const val IMAGE_ID_BATCH_SIZE = 400

internal class ArticleImageIndex(
    private val dao: ArticleImageDao
) {
    suspend fun getImageForArticleByUrl(entryId: Long, imageUrl: String): ArticleImage? =
        dao.getImageForArticleByUrl(entryId, imageUrl)

    suspend fun getImagesForArticle(entryId: Long): List<ArticleImage> =
        dao.getImagesForArticle(entryId)

    suspend fun getImagesForArticles(entryIds: List<Long>): List<ArticleImage> =
        entryIds.chunked(IMAGE_ID_BATCH_SIZE).flatMap { dao.getImagesForArticles(it) }

    fun observeImagesForArticle(entryId: Long): Flow<List<ArticleImage>> =
        dao.observeImagesForArticle(entryId)

    suspend fun insert(image: ArticleImage) {
        dao.insertArticleImage(image)
    }

    suspend fun delete(image: ArticleImage) {
        dao.deleteArticleImage(image)
    }

    suspend fun deleteByIds(ids: List<String>) {
        ids.chunked(IMAGE_ID_BATCH_SIZE).forEach { dao.deleteByIds(it) }
    }

    suspend fun setExpectedImages(entryId: Long, imageUrls: List<String>) {
        val expectedUrls = imageUrls.toSet()
        val existingUrls = dao.getExpectedImageUrls(entryId).toSet()
        (existingUrls - expectedUrls).chunked(IMAGE_ID_BATCH_SIZE).forEach { dao.deleteExpectedImages(entryId, it) }
        val added = (expectedUrls - existingUrls).map { url -> ArticleImageManifest(entryId, url) }
        if (added.isNotEmpty()) dao.insertExpectedImages(added)
    }

    suspend fun countPendingImages(): Int = dao.countPendingImages()

    suspend fun getPendingImages(limit: Int): List<PendingArticleImage> = dao.getPendingImages(limit)

    suspend fun getLeastNeededImages(limit: Int): List<StoredArticleImage> = dao.getLeastNeededImages(limit)

    suspend fun markUnavailable(image: PendingArticleImage) =
        dao.addFailedAttempts(image.entryId, image.originalUrl, MAX_IMAGE_ATTEMPTS)

    suspend fun recordFailedAttempts(images: List<PendingArticleImage>) =
        images.forEach { dao.addFailedAttempts(it.entryId, it.originalUrl, 1) }

    suspend fun retryUnavailableImages() = dao.setFailedAttemptsOfAll(0)

    suspend fun deleteImagesForArticles(entryIds: List<Long>) {
        dao.deleteImagesForArticles(entryIds)
    }

    suspend fun deleteExpectedImagesForArticles(entryIds: List<Long>) {
        dao.deleteExpectedImagesForArticles(entryIds)
    }

    suspend fun clearStoredImages() {
        dao.clearAll()
        dao.setFailedAttemptsOfAll(MAX_IMAGE_ATTEMPTS)
    }

    suspend fun getOrphanedImageEntryIds(limit: Int): List<Long> =
        dao.getOrphanedImageEntryIds(limit)

    suspend fun getOrphanedExpectedEntryIds(limit: Int): List<Long> =
        dao.getOrphanedExpectedEntryIds(limit)

    suspend fun getImagePathsForArticles(entryIds: List<Long>): List<String> =
        dao.getImagePathsForArticles(entryIds)

    suspend fun getImageFilesAfterId(afterId: String, limit: Int): List<ArticleImageFile> =
        dao.getImageFilesAfterId(afterId, limit)

    suspend fun getTotalImageBytes(): Long = dao.getTotalImageBytes()
}
