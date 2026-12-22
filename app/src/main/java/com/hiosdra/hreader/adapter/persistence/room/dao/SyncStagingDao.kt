package com.hiosdra.hreader.adapter.persistence.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.hiosdra.hreader.adapter.persistence.room.entity.StagedArticle
import com.hiosdra.hreader.adapter.persistence.room.entity.SyncRun
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import java.time.Instant

@Dao
interface SyncStagingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<StagedArticle>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun start(run: SyncRun)

    @Query("SELECT EXISTS(SELECT 1 FROM sync_run WHERE slot = 0 AND runId = :runId)")
    suspend fun isCurrent(runId: String): Boolean

    @Query("SELECT * FROM staged_articles WHERE id > :after ORDER BY id LIMIT :limit")
    suspend fun batch(after: String, limit: Int): List<StagedArticle>

    @Query("SELECT feedId, COUNT(*) AS seenCount, MAX(publishedAt) AS latest FROM staged_articles GROUP BY feedId")
    suspend fun counts(): List<StagedFeedCount>

    @Query(
        "UPDATE articles SET status = :readStatus, readAt = :readAt " +
            "WHERE (status IS NULL OR status != :readStatus) AND pendingSync = 0 AND backlogFetchedAt IS NULL " +
            "AND id IN (SELECT articleId FROM saved_articles) " +
            "AND NOT EXISTS (SELECT 1 FROM staged_articles s WHERE s.id = articles.id)"
    )
    suspend fun markMissingSavedRead(readAt: Instant, readStatus: ArticleStatus = ArticleStatus.READ)

    @Query(
        "DELETE FROM articles WHERE (status IS NULL OR status != :readStatus) " +
            "AND pendingSync = 0 AND backlogFetchedAt IS NULL " +
            "AND NOT EXISTS (SELECT 1 FROM staged_articles s WHERE s.id = articles.id)"
    )
    suspend fun pruneMissingUnread(readStatus: ArticleStatus = ArticleStatus.READ)

    @Query("SELECT DISTINCT feedId FROM articles WHERE pendingSync = 1")
    suspend fun pendingFeedIds(): List<Long>

    @Query("DELETE FROM staged_articles")
    suspend fun clearArticles()

    @Query("DELETE FROM sync_run")
    suspend fun clearRun()

    @Transaction
    suspend fun deleteAll() {
        clearArticles()
        clearRun()
    }
}

data class StagedFeedCount(val feedId: Long, val seenCount: Int, val latest: Long)
