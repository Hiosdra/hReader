package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleHistorySourceDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleStoryDao
import com.hiosdra.hreader.core.application.curation.FeedTitleSample
import com.hiosdra.hreader.core.application.curation.FeedVolume
import com.hiosdra.hreader.core.application.curation.titleMatchesMuteKeywords
import com.hiosdra.hreader.core.application.port.out.ArticleMutationStore
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import java.time.Instant

private const val ID_CHUNK = 500

internal class CurationArticleRepository(
    private val articles: ArticleHistorySourceDao,
    private val stories: ArticleStoryDao,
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

    override suspend fun titlesPublishedBetween(start: Instant, end: Instant, limit: Int): List<FeedTitleSample> =
        articles.getCurationArticlesPublishedBetween(start, end, limit).mapNotNull { row ->
            FeedTitleSample(
                entryId = row.articleId.toLongOrNull() ?: return@mapNotNull null,
                feedUrl = row.feedUrl,
                feedTitle = row.feedTitle.orEmpty(),
                url = row.url.trim(),
                title = row.title,
                publishedAt = row.publishedAt,
                storyId = row.storyId
            )
        }

    override suspend fun feedVolumesSince(since: Instant): List<FeedVolume> =
        articles.getFeedVolumesSince(since).map { FeedVolume(it.feedUrl, it.articleCount, it.firstPublishedAt) }

    override suspend fun markMatchingUnreadAsRead(feedUrl: String, keywords: List<String>): Int {
        val matching = articles.getUnreadTitlesForFeed(feedUrl)
            .filter { titleMatchesMuteKeywords(it.title, keywords) }
            .map { it.id }
        if (matching.isNotEmpty()) mutations.updateReadStatus(matching, ArticleStatus.READ)
        return matching.size
    }

    override fun observeUnread(entryIds: Collection<Long>): Flow<Set<Long>> {
        val chunks = entryIds.distinct().map(Long::toString).chunked(ID_CHUNK)
        if (chunks.isEmpty()) return flowOf(emptySet())
        return combine(chunks.map(articles::observeUnreadIds)) { results ->
            results.flatMap { it.mapNotNull(String::toLongOrNull) }.toSet()
        }
    }

    override suspend fun markRead(entryIds: Collection<Long>): Set<Long> {
        val targets = entryIds.distinct()
        if (targets.isEmpty()) return emptySet()
        val siblings = targets.chunked(ID_CHUNK).flatMap { stories.getUnreadStorySiblings(it) }
        val unreadBefore = (targets.map(Long::toString) + siblings).distinct()
            .chunked(ID_CHUNK)
            .flatMap { articles.getUnreadIds(it) }
        targets.map(Long::toString).chunked(ID_CHUNK).forEach { mutations.updateReadStatus(it, ArticleStatus.READ) }
        return unreadBefore.mapNotNull(String::toLongOrNull).toSet()
    }

    override suspend fun markUnread(entryIds: Collection<Long>) {
        entryIds.distinct().map(Long::toString).chunked(ID_CHUNK).forEach {
            mutations.updateReadStatus(it, ArticleStatus.UNREAD)
        }
    }
}
