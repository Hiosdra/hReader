package com.hiosdra.hreader.adapter.persistence.room.dao

import com.hiosdra.hreader.core.domain.model.FeedContentMode
import java.time.Instant
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FeedDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFeeds(feeds: List<FeedEntity>)

    @Query("SELECT * FROM feeds WHERE id = :feedId")
    suspend fun getFeedById(feedId: Long): FeedEntity?

    @Query("SELECT * FROM feeds")
    fun getAllFeeds(): Flow<List<FeedEntity>>

    @Query("SELECT * FROM feeds ORDER BY title COLLATE NOCASE ASC")
    suspend fun getAllFeedsImmediate(): List<FeedEntity>

    @Query("SELECT id FROM feeds")
    suspend fun getAllIds(): List<Long>

    @Query("SELECT COUNT(*) FROM feeds")
    suspend fun countFeeds(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM feeds WHERE LOWER(title) LIKE :titleQuery)")
    suspend fun hasFeedMatchingTitle(titleQuery: String): Boolean

    @Query("UPDATE feeds SET title = :title WHERE id = :feedId")
    suspend fun updateTitle(feedId: Long, title: String)

    @Query("UPDATE feeds SET preloadAiOverview = :enabled WHERE id = :feedId")
    suspend fun updateAiOverviewPreloading(feedId: Long, enabled: Boolean)

    @Query("UPDATE feeds SET preloadAiArticleSummary = :enabled WHERE id = :feedId")
    suspend fun updateAiArticleSummaryPreloading(feedId: Long, enabled: Boolean)

    @Query("UPDATE feeds SET autoMarkRead = :enabled WHERE id = :feedId")
    suspend fun updateAutoMarkRead(feedId: Long, enabled: Boolean)

    @Query("UPDATE feeds SET contentMode = :mode, crawlerChangedAt = :crawlerChangedAt WHERE id = :feedId")
    suspend fun updateContentMode(feedId: Long, mode: FeedContentMode, crawlerChangedAt: Instant?)

    @Query("DELETE FROM feeds WHERE id = :feedId")
    suspend fun deleteById(feedId: Long)

    @Query("DELETE FROM feeds WHERE id IN (:feedIds)")
    suspend fun deleteByIds(feedIds: List<Long>)

    @Query("DELETE FROM feeds")
    suspend fun clearAll()
}
