package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleHistorySourceDao
import com.hiosdra.hreader.core.application.curation.FeedTitleSample
import com.hiosdra.hreader.core.application.curation.titleMatchesMuteKeywords
import com.hiosdra.hreader.core.application.port.out.ArticleMutationStore
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import java.time.Instant

internal class CurationArticleRepository(
    private val articles: ArticleHistorySourceDao,
    private val mutations: ArticleMutationStore
) : CurationArticleSource {
    override suspend fun titlesSince(since: Instant, limit: Int): List<FeedTitleSample> =
        articles.getSourcesPublishedSince(since, limit).mapNotNull { source ->
            val entryId = source.articleId.toLongOrNull() ?: return@mapNotNull null
            val feedUrl = source.feedUrl ?: return@mapNotNull null
            FeedTitleSample(
                entryId = entryId,
                feedUrl = feedUrl,
                feedTitle = source.feedTitle.orEmpty(),
                url = source.url.trim(),
                title = source.title,
                publishedAt = source.publishedAt
            )
        }

    override suspend fun markMatchingUnreadAsRead(feedUrl: String, keywords: List<String>): Int {
        val matching = articles.getUnreadTitlesForFeed(feedUrl)
            .filter { titleMatchesMuteKeywords(it.title, keywords) }
            .map { it.id }
        if (matching.isNotEmpty()) mutations.updateReadStatus(matching, ArticleStatus.READ)
        return matching.size
    }
}
