package com.hiosdra.hreader.adapter.persistence.room.dao

import androidx.room.Dao
import androidx.room.Query
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleHistorySource
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleTitleRow
import com.hiosdra.hreader.adapter.persistence.room.entity.CurationArticleRow
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedVolumeRow
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface ArticleHistorySourceDao {
    @Query(
        """
        SELECT a.id AS articleId, a.url AS url, a.title AS title, a.publishedAt AS publishedAt,
            f.feedUrl AS feedUrl, f.title AS feedTitle
        FROM articles a
        LEFT JOIN feeds f ON f.id = a.feedId
        WHERE a.id IN (:articleIds)
        """
    )
    suspend fun getSources(articleIds: List<String>): List<ArticleHistorySource>

    @Query(
        """
        SELECT a.id AS articleId, a.url AS url, a.title AS title, a.publishedAt AS publishedAt,
            f.feedUrl AS feedUrl, f.title AS feedTitle
        FROM articles a
        LEFT JOIN feeds f ON f.id = a.feedId
        WHERE a.readAt = :markedAt
        """
    )
    suspend fun getSourcesReadAt(markedAt: Instant): List<ArticleHistorySource>

    @Query(
        """
        SELECT COALESCE(
            (SELECT c.content FROM article_contents c WHERE c.entryId = :entryId AND c.content != ''),
            NULLIF(a.fullContent, ''),
            a.content
        )
        FROM articles a
        WHERE a.id = :articleId
        """
    )
    suspend fun getBestContent(entryId: Long, articleId: String): String?

    @Query(
        """
        SELECT a.id AS articleId, a.url AS url, a.title AS title, a.publishedAt AS publishedAt,
            f.feedUrl AS feedUrl, f.title AS feedTitle
        FROM articles a
        INNER JOIN feeds f ON f.id = a.feedId
        WHERE a.publishedAt >= :since
        ORDER BY a.publishedAt DESC
        LIMIT :limit
        """
    )
    suspend fun getSourcesPublishedSince(since: Instant, limit: Int): List<ArticleHistorySource>

    @Query(
        """
        SELECT a.id AS id, a.title AS title
        FROM articles a
        INNER JOIN feeds f ON f.id = a.feedId
        WHERE f.feedUrl = :feedUrl AND (a.status IS NULL OR a.status != :readStatus)
        """
    )
    suspend fun getUnreadTitlesForFeed(
        feedUrl: String,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<ArticleTitleRow>

    @Query(
        """
        SELECT a.id AS articleId, a.url AS url, a.title AS title, a.publishedAt AS publishedAt,
            f.feedUrl AS feedUrl, f.title AS feedTitle, l.storyId AS storyId
        FROM articles a
        INNER JOIN feeds f ON f.id = a.feedId
        LEFT JOIN article_story_links l ON l.entryId = CAST(a.id AS INTEGER)
        WHERE a.publishedAt >= :start AND a.publishedAt < :end
        ORDER BY a.publishedAt DESC
        LIMIT :limit
        """
    )
    suspend fun getCurationArticlesPublishedBetween(start: Instant, end: Instant, limit: Int): List<CurationArticleRow>

    @Query(
        """
        SELECT f.feedUrl AS feedUrl, COUNT(*) AS articleCount, MIN(a.publishedAt) AS firstPublishedAt
        FROM articles a
        INNER JOIN feeds f ON f.id = a.feedId
        WHERE a.publishedAt >= :since
        GROUP BY f.feedUrl
        """
    )
    suspend fun getFeedVolumesSince(since: Instant): List<FeedVolumeRow>

    @Query("SELECT id FROM articles WHERE id IN (:articleIds) AND (status IS NULL OR status != :readStatus)")
    fun observeUnreadIds(
        articleIds: List<String>,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): Flow<List<String>>

    @Query("SELECT id FROM articles WHERE id IN (:articleIds) AND (status IS NULL OR status != :readStatus)")
    suspend fun getUnreadIds(
        articleIds: List<String>,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>
}
