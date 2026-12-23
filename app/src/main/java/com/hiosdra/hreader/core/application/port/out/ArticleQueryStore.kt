package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import com.hiosdra.hreader.core.domain.model.ArticleStatusCounts
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.core.domain.model.Feed
import kotlinx.coroutines.flow.Flow

enum class ListDirection { BEFORE, AFTER }

interface ArticleQueryStore {
    suspend fun listWindow(query: ArticleListQuery, articleId: Long, radius: Int): ArticleListWindow
    suspend fun listNeighbours(
        query: ArticleListQuery,
        articleId: Long,
        direction: ListDirection,
        limit: Int
    ): List<Long>
    fun observeStatusCounts(feedId: Long?): Flow<ArticleStatusCounts>
    fun getArticlesByIds(ids: List<Long>): Flow<List<Entry>>
    suspend fun getFeed(feedId: Long): Feed?
}
