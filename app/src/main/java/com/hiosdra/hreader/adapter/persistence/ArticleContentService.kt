package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleContentDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleRecordDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleContent
import com.hiosdra.hreader.core.application.port.out.ArticleImageStore
import com.hiosdra.hreader.core.application.port.out.CredibilityStore
import com.hiosdra.hreader.core.domain.model.ArticleContentDelivery
import com.hiosdra.hreader.core.domain.model.ArticleContentSource
import com.hiosdra.hreader.core.domain.model.ArticleText
import kotlinx.coroutines.sync.Semaphore
import java.time.Instant

internal class ArticleContentService(
    private val reader: ArticleContentReader,
    private val preparation: ArticleContentPreparationService,
    private val articleContentDao: ArticleContentDao,
    private val articleRecordDao: ArticleRecordDao,
    private val articleImageStore: ArticleImageStore,
    private val credibilityStore: CredibilityStore,
    private val imageDownloads: ArticleImageDownloadCoordinator
) {
    suspend fun getArticleContent(
        entryId: Long,
        url: String,
        allowNetwork: Boolean,
        imageLimiter: Semaphore? = null
    ): ArticleText = when (val selection = reader.read(entryId, url, allowNetwork)) {
        is ArticleContentSelection.Stored -> prepareStoredContent(
            entryId,
            selection.content,
            allowNetwork,
            imageLimiter
        )
        is ArticleContentSelection.Acquired -> storeContent(
            entryId,
            url,
            selection.content,
            selection.source,
            selection.delivery,
            selection.isFeedContent,
            allowNetwork,
            imageLimiter
        )
    }

    private suspend fun prepareStoredContent(
        entryId: Long,
        stored: ArticleContent,
        allowNetwork: Boolean,
        imageLimiter: Semaphore?
    ): ArticleText {
        val prepared = preparation.prepareStored(entryId, stored)
        storeExpectedImagesAndScheduleDownloads(
            entryId,
            prepared,
            allowNetwork,
            imageLimiter
        )
        val updated = stored.copy(
            content = prepared.html,
            isPrepared = true,
            leadImageUrl = prepared.leadImageUrl,
            imageUrls = ArticleContentImageManifest.encode(prepared.imageUrls)
        )
        if (updated != stored) articleContentDao.insertArticleContent(updated)
        return ArticleText(
            html = prepared.html,
            leadImageUrl = prepared.leadImageUrl,
            source = stored.source,
            fetchedAt = stored.fetchedAt,
            sourceUrl = stored.url,
            delivery = ArticleContentDelivery.LOCAL_STORAGE
        )
    }

    private suspend fun storeContent(
        entryId: Long,
        url: String,
        sourceContent: String,
        source: ArticleContentSource,
        delivery: ArticleContentDelivery,
        isFeedContent: Boolean,
        allowNetwork: Boolean,
        imageLimiter: Semaphore?
    ): ArticleText {
        credibilityStore.invalidateForEntries(listOf(entryId))
        val prepared = preparation.prepare(entryId, sourceContent, url)
        val fetchedAt = Instant.now()
        storeExpectedImagesAndScheduleDownloads(
            entryId,
            prepared,
            allowNetwork,
            imageLimiter
        )
        articleContentDao.insertArticleContent(
            ArticleContent(
                entryId = entryId,
                content = prepared.html,
                fetchedAt = fetchedAt,
                url = url,
                source = source,
                isPrepared = true,
                leadImageUrl = prepared.leadImageUrl,
                imageUrls = ArticleContentImageManifest.encode(prepared.imageUrls)
            )
        )
        if (source == ArticleContentSource.FULL && !isFeedContent) {
            articleRecordDao.setFullContent(entryId.toString(), sourceContent)
        }
        return ArticleText(
            html = prepared.html,
            leadImageUrl = prepared.leadImageUrl,
            source = source,
            fetchedAt = fetchedAt,
            sourceUrl = url,
            delivery = delivery
        )
    }

    private suspend fun storeExpectedImagesAndScheduleDownloads(
        entryId: Long,
        prepared: PreparedArticle,
        allowNetwork: Boolean,
        imageLimiter: Semaphore?
    ) {
        val expectedImages = (listOfNotNull(prepared.leadImageUrl) + prepared.imageUrls).filter(::isRemoteImage)
        articleImageStore.setExpectedImages(entryId, expectedImages)
        if (allowNetwork) imageDownloads.schedule(entryId, prepared.leadImageUrl, imageLimiter)
    }

    private fun isRemoteImage(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
}
