package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleRecordDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleContent
import com.hiosdra.hreader.core.application.content.ArticleHtmlTransformer
import com.hiosdra.hreader.core.application.content.FeedBoilerplate
import com.hiosdra.hreader.core.application.content.leadImageUrl
import com.hiosdra.hreader.core.application.content.prepareArticleImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class PreparedArticle(
    val html: String,
    val imageUrls: List<String>,
    val leadImageUrl: String?
)

internal object ArticleContentImageManifest {
    private const val IMAGE_URL_SEPARATOR = "\u001e"
    private const val EMPTY_IMAGE_MANIFEST = "\u0000"

    fun decode(manifest: String): List<String> = manifest
        .takeUnless { it == EMPTY_IMAGE_MANIFEST }
        ?.split(IMAGE_URL_SEPARATOR)
        ?.filter { it.isNotBlank() }
        .orEmpty()

    fun encode(imageUrls: List<String>): String = imageUrls
        .joinToString(IMAGE_URL_SEPARATOR)
        .ifEmpty { EMPTY_IMAGE_MANIFEST }
}

private val PREPARED_CLEANUP_MARKERS = arrayOf(
    "<h1", "<h2", "<h3",
    "<base", "<script", "<iframe", "<frame", "<object", "<embed", "<video", "<audio", "<form",
    "<button", "<input", "<select", "<textarea", "<svg", "<ins"
)

internal class ArticleContentPreparationService(
    private val embeddedMediaLabel: () -> String,
    private val articleRecordDao: ArticleRecordDao,
    private val boilerplate: FeedBoilerplateSource
) {
    suspend fun prepare(entryId: Long, content: String, baseUrl: String): PreparedArticle {
        val article = articleRecordDao.getArticlesImmediate(listOf(entryId.toString())).firstOrNull()
        val feedBoilerplate = article?.let { boilerplate.forFeed(it.feedId) } ?: FeedBoilerplate.NONE
        return withContext(Dispatchers.Default) {
            val images = prepareArticleImages(
                content,
                baseUrl,
                embeddedMediaLabel(),
                article?.title.orEmpty(),
                feedBoilerplate
            )
            PreparedArticle(
                html = images.html,
                imageUrls = images.imageUrls,
                leadImageUrl = leadImageUrl(
                    enclosureUrl = article?.enclosures?.firstOrNull { it.isImage }?.url,
                    feedContent = article?.content,
                    bodyImageUrls = images.imageUrls,
                    baseUri = baseUrl
                )
            )
        }
    }

    suspend fun prepareStored(entryId: Long, stored: ArticleContent): PreparedArticle {
        val storedImageUrls = ArticleContentImageManifest.decode(stored.imageUrls)
        if (!stored.isPrepared || stored.imageUrls.isEmpty()) {
            return prepare(entryId, stored.content, stored.url)
        }

        val needsNormalization = mightNeedPreparedNormalization(stored.content)
        if (!needsNormalization && !boilerplate.hasNonEmptyCachedBoilerplate()) {
            return PreparedArticle(stored.content, storedImageUrls, stored.leadImageUrl)
        }

        val article = articleRecordDao.getArticlesImmediate(listOf(entryId.toString())).firstOrNull()
        val feedBoilerplate = article?.let { boilerplate.cachedForFeed(it.feedId) } ?: FeedBoilerplate.NONE
        if (feedBoilerplate.isEmpty && !needsNormalization) {
            return PreparedArticle(stored.content, storedImageUrls, stored.leadImageUrl)
        }

        val normalizedContent = withContext(Dispatchers.Default) {
            ArticleHtmlTransformer.transform(
                html = stored.content,
                baseUrl = stored.url,
                articleTitle = article?.title.orEmpty(),
                embeddedMediaLabel = embeddedMediaLabel(),
                boilerplate = feedBoilerplate
            )
        }
        return PreparedArticle(normalizedContent, storedImageUrls, stored.leadImageUrl)
    }

    private fun mightNeedPreparedNormalization(html: String): Boolean {
        for (marker in PREPARED_CLEANUP_MARKERS) {
            if (html.contains(marker, ignoreCase = true)) return true
        }
        return false
    }
}
