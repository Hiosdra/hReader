package com.hiosdra.hreader.adapter.persistence.room.dao

import androidx.room.Dao
import androidx.room.Query
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleHistorySource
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
}
