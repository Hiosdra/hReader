package com.hiosdra.hreader.core.application.port.out

import kotlinx.coroutines.flow.Flow

const val PLATED_IMAGE_SUFFIX = ".plate.png"

enum class ImageDownloadOutcome {
    STORED,
    UNAVAILABLE,
    FAILED,
    SKIPPED
}

interface ArticleImageStore {
    suspend fun getLocalImagePath(entryId: Long, imageUrl: String): String?
    suspend fun getLocalImagePaths(entryId: Long): Map<String, String>
    suspend fun getLocalImagePaths(entryIds: List<Long>): Map<Long, Map<String, String>> =
        entryIds.distinct().associateWith { entryId -> getLocalImagePaths(entryId) }
    fun observeLocalImagePaths(entryId: Long): Flow<Map<String, String>>
    suspend fun downloadAndStoreImage(entryId: Long, imageUrl: String): ImageDownloadOutcome
    suspend fun setExpectedImages(entryId: Long, imageUrls: List<String>)
    suspend fun invalidateArticleImages(entryId: Long)
    suspend fun clearAll()
}
