package com.hiosdra.hreader.adapter.persistence.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEmbedding
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleStoryLink
import com.hiosdra.hreader.adapter.persistence.room.entity.StoredEmbeddingRow
import com.hiosdra.hreader.adapter.persistence.room.entity.StoryCandidateRow
import com.hiosdra.hreader.adapter.persistence.room.entity.UrlEmbeddingRow
import com.hiosdra.hreader.adapter.persistence.room.entity.UrlStoryCandidateRow
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import java.time.Instant

@Dao
abstract class ArticleStoryDao {
    @Query(
        """
        SELECT a.id AS articleId, a.title AS title, a.preview AS preview, a.publishedAt AS publishedAt,
            f.feedUrl AS feedUrl
        FROM articles a
        INNER JOIN feeds f ON f.id = a.feedId
        LEFT JOIN article_embeddings e ON a.id = CAST(e.entryId AS TEXT) AND e.modelId = :modelId
        WHERE a.publishedAt >= :since AND e.entryId IS NULL
        ORDER BY a.publishedAt DESC
        LIMIT :limit
        """
    )
    abstract suspend fun getArticlesMissingEmbedding(since: Instant, modelId: String, limit: Int): List<StoryCandidateRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertEmbeddings(embeddings: List<ArticleEmbedding>)

    @Query(
        """
        SELECT e.entryId AS entryId, e.vector AS vector, a.publishedAt AS publishedAt, f.feedUrl AS feedUrl
        FROM article_embeddings e
        INNER JOIN articles a ON a.id = CAST(e.entryId AS TEXT)
        INNER JOIN feeds f ON f.id = a.feedId
        WHERE a.publishedAt >= :since AND e.modelId = :modelId
        """
    )
    abstract suspend fun getEmbeddingsSince(since: Instant, modelId: String): List<StoredEmbeddingRow>

    @Query(
        """
        SELECT a.url AS url, f.feedUrl AS feedUrl, e.vector AS vector
        FROM article_embeddings e
        INNER JOIN articles a ON a.id = CAST(e.entryId AS TEXT)
        INNER JOIN feeds f ON f.id = a.feedId
        WHERE e.modelId = :modelId AND a.url IN (:urls)
        """
    )
    abstract suspend fun getEmbeddingsForUrls(urls: List<String>, modelId: String): List<UrlEmbeddingRow>

    @Query(
        """
        SELECT a.id AS articleId, a.url AS url, f.feedUrl AS feedUrl, a.title AS title, a.preview AS preview,
            a.publishedAt AS publishedAt
        FROM articles a
        INNER JOIN feeds f ON f.id = a.feedId
        LEFT JOIN article_embeddings e ON a.id = CAST(e.entryId AS TEXT) AND e.modelId = :modelId
        WHERE e.entryId IS NULL AND a.url IN (:urls)
        """
    )
    abstract suspend fun getArticlesForUrlsMissingEmbedding(urls: List<String>, modelId: String): List<UrlStoryCandidateRow>

    @Query("DELETE FROM article_story_links WHERE entryId IN (:entryIds)")
    abstract suspend fun deleteLinks(entryIds: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertLinks(links: List<ArticleStoryLink>)

    @Transaction
    open suspend fun replaceLinks(windowEntryIds: List<Long>, links: List<ArticleStoryLink>) {
        windowEntryIds.chunked(SQLITE_CHUNK).forEach { deleteLinks(it) }
        if (links.isNotEmpty()) insertLinks(links)
    }

    @Query(
        """
        SELECT a.id FROM article_story_links mine
        INNER JOIN article_story_links other ON other.storyId = mine.storyId AND other.entryId != mine.entryId
        INNER JOIN articles a ON a.id = CAST(other.entryId AS TEXT)
        WHERE mine.entryId IN (:entryIds) AND (a.status IS NULL OR a.status != :readStatus)
        """
    )
    abstract suspend fun getUnreadStorySiblings(
        entryIds: List<Long>,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>

    @Query("DELETE FROM article_embeddings WHERE CAST(entryId AS TEXT) NOT IN (SELECT id FROM articles)")
    abstract suspend fun deleteOrphanEmbeddings(): Int

    @Query("DELETE FROM article_story_links WHERE CAST(entryId AS TEXT) NOT IN (SELECT id FROM articles)")
    abstract suspend fun deleteOrphanLinks(): Int

    @Query("DELETE FROM article_embeddings")
    abstract suspend fun clearEmbeddings()

    @Query("DELETE FROM article_story_links")
    abstract suspend fun clearLinks()

    private companion object {
        const val SQLITE_CHUNK = 500
    }
}
