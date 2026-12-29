package com.hiosdra.hreader.adapter.persistence

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.insertSeparators
import androidx.paging.map
import androidx.room.InvalidationTracker
import com.hiosdra.hreader.adapter.persistence.room.buildFtsMatchQuery
import com.hiosdra.hreader.adapter.persistence.room.buildLikePattern
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleCountsRow
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleQueryDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleWindowSummary
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleListItem as RoomArticleListItem
import com.hiosdra.hreader.core.application.port.out.ArticleListWindow
import com.hiosdra.hreader.core.application.port.out.ArticleQueryStore
import com.hiosdra.hreader.core.application.port.out.ListDirection
import com.hiosdra.hreader.core.domain.model.ArticleListItem
import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import com.hiosdra.hreader.core.domain.model.ArticleStatusCounts
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.core.domain.model.Feed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId

private val PAGING_CONFIG = PagingConfig(
    pageSize = 40,
    prefetchDistance = 20,
    maxSize = 200,
    enablePlaceholders = false
)

private val LIST_TABLES = arrayOf("articles", "feeds", "article_story_links")
private val SEARCH_TABLES = arrayOf("articles", "feeds", "article_story_links", "articles_fts")

internal class ArticleQueryRepository(
    private val articleQueryDao: ArticleQueryDao,
    private val feedDao: FeedDao,
    private val invalidationTracker: InvalidationTracker? = null,
    observerScope: CoroutineScope? = null
) : ArticleQueryStore {
    private val pagingObserverScope: CoroutineScope =
        observerScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal fun createPagingSource(query: ArticleListQuery): PagingSource<Int, RoomArticleListItem> {
        val match = buildFtsMatchQuery(query.searchQuery.trim())
        val titleQuery = match?.let { buildLikePattern(query.searchQuery) }
        val tables = if (match == null) LIST_TABLES else SEARCH_TABLES
        return ArticleListPagingSource(invalidationTracker, pagingObserverScope, tables) { limit, offset ->
            when {
                match == null && query.feedId == null -> articleQueryDao.loadAllArticlesPage(
                    includeRead = query.includeRead,
                    sessionStart = query.sessionStart,
                    limit = limit,
                    offset = offset
                )
                match == null -> articleQueryDao.loadFeedArticlesPage(
                    feedId = checkNotNull(query.feedId),
                    includeRead = query.includeRead,
                    sessionStart = query.sessionStart,
                    limit = limit,
                    offset = offset
                )
                query.feedId == null -> {
                    val like = checkNotNull(titleQuery)
                    if (feedDao.hasFeedMatchingTitle(like)) {
                        articleQueryDao.loadSearchResultsAcrossFeedsPage(
                            includeRead = query.includeRead,
                            sessionStart = query.sessionStart,
                            ftsQuery = match,
                            titleQuery = like,
                            limit = limit,
                            offset = offset
                        )
                    } else {
                        articleQueryDao.loadFtsSearchResultsAcrossFeedsPage(
                            includeRead = query.includeRead,
                            sessionStart = query.sessionStart,
                            ftsQuery = match,
                            limit = limit,
                            offset = offset
                        )
                    }
                }
                else -> {
                    val like = checkNotNull(titleQuery)
                    if (feedDao.hasFeedMatchingTitle(like)) {
                        articleQueryDao.loadSearchResultsInFeedPage(
                            feedId = query.feedId,
                            includeRead = query.includeRead,
                            sessionStart = query.sessionStart,
                            ftsQuery = match,
                            titleQuery = like,
                            limit = limit,
                            offset = offset
                        )
                    } else {
                        articleQueryDao.loadFtsSearchResultsInFeedPage(
                            feedId = query.feedId,
                            includeRead = query.includeRead,
                            sessionStart = query.sessionStart,
                            ftsQuery = match,
                            limit = limit,
                            offset = offset
                        )
                    }
                }
            }
        }
    }

    fun pageArticles(query: ArticleListQuery): Flow<PagingData<ArticleListItem>> {
        return Pager(PAGING_CONFIG) { createPagingSource(query) }.flow
            .map { page -> page.map { ArticleListItem.Article(it.toListEntry()) } }
            .map { page ->
                val zone = ZoneId.systemDefault()
                page.insertSeparators { before, after ->
                    val afterArticle = when (after) {
                        is ArticleListItem.Article -> after.entry
                        else -> return@insertSeparators null
                    }
                    val beforeDate = when (before) {
                        is ArticleListItem.Article -> before.entry.publishedAt
                            .atZone(zone)
                            .toLocalDate()
                        else -> null
                    }
                    val afterDate = afterArticle.publishedAt
                        .atZone(zone)
                        .toLocalDate()
                    if (beforeDate != afterDate) ArticleListItem.DayHeader(afterDate) else null
                }
            }
    }

    override suspend fun listWindow(
        query: ArticleListQuery,
        articleId: Long,
        radius: Int
    ): ArticleListWindow {
        val id = articleId.toString()
        val publishedAt = articleQueryDao.getPublishedAt(id) ?: return ArticleListWindow(emptyList(), 0, 0, 0)
        val match = query.searchMatch()
        val summary = summarizeWindow(query, id, publishedAt, match)
        val before = fetchNeighbours(query, id, publishedAt, match, ListDirection.BEFORE, radius)
        val after = fetchNeighbours(query, id, publishedAt, match, ListDirection.AFTER, radius)
        return ArticleListWindow(
            ids = before + articleId + after,
            totalCount = if (summary.visibleCount > 0) summary.totalCount else summary.totalCount + 1,
            windowStartIndex = (summary.beforeCount - before.size).coerceAtLeast(0),
            currentIndex = before.size
        )
    }

    override suspend fun listNeighbours(
        query: ArticleListQuery,
        articleId: Long,
        direction: ListDirection,
        limit: Int
    ): List<Long> {
        val id = articleId.toString()
        val publishedAt = articleQueryDao.getPublishedAt(id) ?: return emptyList()
        return fetchNeighbours(query, id, publishedAt, query.searchMatch(), direction, limit)
    }

    private suspend fun summarizeWindow(
        query: ArticleListQuery,
        articleId: String,
        publishedAt: Instant,
        match: SearchMatch?
    ): ArticleWindowSummary = when {
        match == null && query.feedId == null -> articleQueryDao.summarizeAllArticlesWindow(
            articleId = articleId,
            publishedAt = publishedAt,
            includeRead = query.includeRead,
            sessionStart = query.sessionStart
        )
        match == null -> articleQueryDao.summarizeFeedArticlesWindow(
            feedId = checkNotNull(query.feedId),
            articleId = articleId,
            publishedAt = publishedAt,
            includeRead = query.includeRead,
            sessionStart = query.sessionStart
        )
        query.feedId == null -> articleQueryDao.summarizeSearchWindowAcrossFeeds(
            articleId = articleId,
            publishedAt = publishedAt,
            includeRead = query.includeRead,
            sessionStart = query.sessionStart,
            ftsQuery = match.fts,
            titleQuery = match.title
        )
        else -> articleQueryDao.summarizeSearchWindowInFeed(
            feedId = query.feedId,
            articleId = articleId,
            publishedAt = publishedAt,
            includeRead = query.includeRead,
            sessionStart = query.sessionStart,
            ftsQuery = match.fts,
            titleQuery = match.title
        )
    }

    private suspend fun fetchNeighbours(
        query: ArticleListQuery,
        articleId: String,
        publishedAt: Instant,
        match: SearchMatch?,
        direction: ListDirection,
        limit: Int
    ): List<Long> = when (direction) {
        ListDirection.BEFORE -> when {
            match == null && query.feedId == null -> articleQueryDao.getAllArticlesBefore(
                articleId = articleId,
                publishedAt = publishedAt,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                limit = limit
            )
            match == null -> articleQueryDao.getFeedArticlesBefore(
                feedId = checkNotNull(query.feedId),
                articleId = articleId,
                publishedAt = publishedAt,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                limit = limit
            )
            query.feedId == null -> articleQueryDao.getSearchArticlesBeforeAcrossFeeds(
                articleId = articleId,
                publishedAt = publishedAt,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                ftsQuery = match.fts,
                titleQuery = match.title,
                limit = limit
            )
            else -> articleQueryDao.getSearchArticlesBeforeInFeed(
                feedId = query.feedId,
                articleId = articleId,
                publishedAt = publishedAt,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                ftsQuery = match.fts,
                titleQuery = match.title,
                limit = limit
            )
        }.asReversed()
        ListDirection.AFTER -> when {
            match == null && query.feedId == null -> articleQueryDao.getAllArticlesAfter(
                articleId = articleId,
                publishedAt = publishedAt,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                limit = limit
            )
            match == null -> articleQueryDao.getFeedArticlesAfter(
                feedId = checkNotNull(query.feedId),
                articleId = articleId,
                publishedAt = publishedAt,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                limit = limit
            )
            query.feedId == null -> articleQueryDao.getSearchArticlesAfterAcrossFeeds(
                articleId = articleId,
                publishedAt = publishedAt,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                ftsQuery = match.fts,
                titleQuery = match.title,
                limit = limit
            )
            else -> articleQueryDao.getSearchArticlesAfterInFeed(
                feedId = query.feedId,
                articleId = articleId,
                publishedAt = publishedAt,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                ftsQuery = match.fts,
                titleQuery = match.title,
                limit = limit
            )
        }
    }.toArticleIds("the reader's list")

    private fun ArticleListQuery.searchMatch(): SearchMatch? =
        buildFtsMatchQuery(searchQuery.trim())?.let { SearchMatch(it, buildLikePattern(searchQuery)) }

    private data class SearchMatch(val fts: String, val title: String)

    override fun observeStatusCounts(feedId: Long?): Flow<ArticleStatusCounts> =
        (feedId?.let(articleQueryDao::observeCountsInFeed)
            ?: articleQueryDao.observeCountsAcrossFeeds())
            .map(ArticleCountsRow::toDomain)

    override fun getArticlesByIds(ids: List<Long>): Flow<List<Entry>> =
        articleQueryDao.getArticlesWithFeedByIds(ids.map { it.toString() })
            .distinctUntilChanged()
            .map { rows -> rows.map { it.toEntry() } }
            .flowOn(Dispatchers.Default)

    override suspend fun getFeed(feedId: Long): Feed? = feedDao.getFeedById(feedId)?.toArticleFeed()
}

private fun ArticleCountsRow.toDomain() = ArticleStatusCounts(
    unread = unreadCount,
    read = readCount
)
