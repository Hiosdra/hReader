package com.hiosdra.hreader.adapter.persistence.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleTriageEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.TriageCandidateRow
import com.hiosdra.hreader.adapter.persistence.room.entity.TriageFeedRow
import com.hiosdra.hreader.adapter.persistence.room.entity.TriageItemRow
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
abstract class ArticleTriageDao {
    @Query("SELECT id, feedUrl, title FROM feeds WHERE id = :feedId")
    abstract suspend fun getFeed(feedId: Long): TriageFeedRow?

    @Query(
        """
        SELECT a.id AS articleId, f.feedUrl AS feedUrl, f.title AS feedTitle, a.url AS url, a.title AS title,
            a.preview AS preview, e.vector AS vector, t.label AS currentLabel, t.interestScore AS currentScore, t.keptByUser AS kept,
            EXISTS (
                SELECT 1 FROM article_story_links mine
                INNER JOIN article_story_links other ON other.storyId = mine.storyId AND other.entryId != mine.entryId
                INNER JOIN articles o ON o.id = CAST(other.entryId AS TEXT)
                WHERE mine.entryId = CAST(a.id AS INTEGER) AND o.status = :readStatus
            ) AS storyAlreadyRead
        FROM articles a
        INNER JOIN feeds f ON f.id = a.feedId
        LEFT JOIN article_embeddings e ON e.entryId = CAST(a.id AS INTEGER) AND e.modelId = :modelId
        LEFT JOIN article_triage t ON t.entryId = CAST(a.id AS INTEGER)
        WHERE (t.entryId IS NULL OR (t.label != :noiseLabel AND t.keptByUser = 0))
            AND a.publishedAt >= :since
            AND (a.status IS NULL OR a.status != :readStatus)
            AND (:feedUrl IS NULL OR f.feedUrl = :feedUrl)
        ORDER BY t.entryId IS NOT NULL, t.classifiedAt, a.publishedAt DESC
        LIMIT :limit
        """
    )
    abstract suspend fun getPendingCandidates(
        since: Instant,
        modelId: String,
        limit: Int,
        feedUrl: String?,
        noiseLabel: String = "NOISE",
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<TriageCandidateRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(results: List<ArticleTriageEntity>)

    @Query("SELECT entryId FROM article_triage WHERE keptByUser = 1 AND entryId IN (:entryIds)")
    protected abstract suspend fun keptAmong(entryIds: List<Long>): List<Long>

    @Transaction
    open suspend fun upsertClassified(results: List<ArticleTriageEntity>) {
        val kept = results.map { it.entryId }.chunked(SQLITE_CHUNK).flatMap { keptAmong(it) }.toSet()
        val fresh = results.filterNot { it.entryId in kept }
        if (fresh.isNotEmpty()) upsert(fresh)
    }

    @Query(
        """
        SELECT a.id AS articleId, a.title AS title, a.publishedAt AS publishedAt,
            t.label AS label, t.noiseReason AS noiseReason, t.interestScore AS interestScore,
            t.keptByUser AS keptByUser
        FROM articles a
        LEFT JOIN article_triage t ON t.entryId = CAST(a.id AS INTEGER)
        WHERE a.feedId = :feedId AND (a.status IS NULL OR a.status != :readStatus)
        ORDER BY a.publishedAt DESC
        LIMIT :limit
        """
    )
    abstract fun observeFeed(
        feedId: Long,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): Flow<List<TriageItemRow>>

    @Query(
        "SELECT TRIM(a.url) FROM article_triage t INNER JOIN articles a ON t.entryId = CAST(a.id AS INTEGER) " +
            "WHERE t.keptByUser = 1"
    )
    abstract suspend fun keptArticleUrls(): List<String>

    @Query(
        """
        SELECT a.title FROM article_triage t
        INNER JOIN articles a ON t.entryId = CAST(a.id AS INTEGER)
        INNER JOIN feeds f ON f.id = a.feedId
        WHERE t.keptByUser = 1 AND f.feedUrl = :feedUrl
        ORDER BY t.classifiedAt DESC
        LIMIT :limit
        """
    )
    abstract suspend fun keptTitles(feedUrl: String, limit: Int): List<String>

    @Query("DELETE FROM article_triage WHERE CAST(entryId AS TEXT) NOT IN (SELECT id FROM articles)")
    abstract suspend fun deleteOrphans(): Int

    @Query("DELETE FROM article_triage")
    abstract suspend fun clearAll()

    private companion object {
        const val SQLITE_CHUNK = 500
    }
}
