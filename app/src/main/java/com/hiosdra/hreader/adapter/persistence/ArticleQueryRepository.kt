package com.hiosdra.hreader.adapter.persistence

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.insertSeparators
import androidx.paging.map
import com.hiosdra.hreader.adapter.persistence.room.buildFtsMatchQuery
import com.hiosdra.hreader.adapter.persistence.room.buildLikePattern
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleQueryDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleCountsRow
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedDao
import com.hiosdra.hreader.core.application.port.out.ArticleListWindow
import com.hiosdra.hreader.core.application.port.out.ArticleQueryStore
import com.hiosdra.hreader.core.application.port.out.ListDirection
import com.hiosdra.hreader.core.domain.model.ArticleListItem
import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import com.hiosdra.hreader.core.domain.model.ArticleStatusCounts
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.core.domain.model.Feed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.ZoneId

private val PAGING_CONFIG = PagingConfig(
    pageSize = 40,
    prefetchDistance = 20,
    maxSize = 200,
    enablePlaceholders = false
)

internal class ArticleQueryRepository(
    private val articleQueryDao: ArticleQueryDao,
    private val feedDao: FeedDao
) : ArticleQueryStore {
    fun pageArticles(query: ArticleListQuery): Flow<PagingData<ArticleListItem>> {
        val match = buildFtsMatchQuery(query.searchQuery.trim())
        return Pager(PAGING_CONFIG) {
            when {
                match == null && query.feedId == null -> articleQueryDao.pageAllArticles(
                    includeRead = query.includeRead,
                    sessionStart = query.sessionStart
                )
                match == null -> articleQueryDao.pageFeedArticles(
                    feedId = checkNotNull(query.feedId),
                    includeRead = query.includeRead,
                    sessionStart = query.sessionStart
                )
                query.feedId == null -> articleQueryDao.pageSearchResultsAcrossFeeds(
                    includeRead = query.includeRead,
                    sessionStart = query.sessionStart,
                    ftsQuery = match,
                    titleQuery = buildLikePattern(query.searchQuery)
                )
                else -> articleQueryDao.pageSearchResultsInFeed(
                    feedId = query.feedId,
                    includeRead = query.includeRead,
                    sessionStart = query.sessionStart,
                    ftsQuery = match,
                    titleQuery = buildLikePattern(query.searchQuery)
                )
            }
        }.flow
            .map { page -> page.map { ArticleListItem.Article(it.toListEntry()) } }
            .map { page ->
                page.insertSeparators { before, after ->
                    val afterArticle = when (after) {
                        is ArticleListItem.Article -> after.entry
                        else -> return@insertSeparators null
                    }
                    val beforeDate = when (before) {
                        is ArticleListItem.Article -> before.entry.publishedAt
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                        else -> null
                    }
                    val afterDate = afterArticle.publishedAt
                        .atZone(ZoneId.systemDefault())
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
        val total = articleQueryDao.countList(
            feedId = query.feedId,
            includeRead = query.includeRead,
            sessionStart = query.sessionStart,
            ftsQuery = match?.fts,
            titleQuery = match?.title
        )
        val selectedIsListed = articleQueryDao.countVisibleArticle(
            articleId = id,
            feedId = query.feedId,
            includeRead = query.includeRead,
            sessionStart = query.sessionStart,
            ftsQuery = match?.fts,
            titleQuery = match?.title
        ) > 0
        val position = articleQueryDao.countArticlesBefore(
            articleId = id,
            publishedAt = publishedAt,
            feedId = query.feedId,
            includeRead = query.includeRead,
            sessionStart = query.sessionStart,
            ftsQuery = match?.fts,
            titleQuery = match?.title
        )
        val before = listNeighbours(query, articleId, ListDirection.BEFORE, radius)
        val after = listNeighbours(query, articleId, ListDirection.AFTER, radius)
        return ArticleListWindow(
            ids = before + articleId + after,
            totalCount = if (selectedIsListed) total else total + 1,
            windowStartIndex = (position - before.size).coerceAtLeast(0),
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
        val match = query.searchMatch()
        return when (direction) {
            ListDirection.BEFORE -> articleQueryDao.getListWindowBefore(
                articleId = id,
                publishedAt = publishedAt,
                feedId = query.feedId,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                ftsQuery = match?.fts,
                titleQuery = match?.title,
                limit = limit
            ).asReversed()
            ListDirection.AFTER -> articleQueryDao.getListWindowAfter(
                articleId = id,
                publishedAt = publishedAt,
                feedId = query.feedId,
                includeRead = query.includeRead,
                sessionStart = query.sessionStart,
                ftsQuery = match?.fts,
                titleQuery = match?.title,
                limit = limit
            )
        }.toArticleIds("the reader's list")
    }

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
