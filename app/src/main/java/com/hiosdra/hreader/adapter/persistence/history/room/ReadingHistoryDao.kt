package com.hiosdra.hreader.adapter.persistence.history.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ReadingHistoryDao {
    @Insert
    abstract suspend fun insertSession(session: ReadingSessionEntity)

    @Query("DELETE FROM reading_sessions WHERE entryId = :entryId AND startedAt = :startedAt")
    abstract suspend fun deleteSession(entryId: Long, startedAt: Long)

    @Transaction
    open suspend fun saveSession(session: ReadingSessionEntity) {
        deleteSession(session.entryId, session.startedAt)
        insertSession(session)
    }

    @Insert
    abstract suspend fun insertInteractions(events: List<InteractionEventEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertImpressionIfAbsent(impression: ListImpressionEntity): Long

    @Query(
        """
        UPDATE list_impressions
        SET seenCount = seenCount + 1, lastSeenAt = :seenAt,
            title = COALESCE(:title, title), feedTitle = COALESCE(:feedTitle, feedTitle)
        WHERE articleKey = :articleKey
        """
    )
    abstract suspend fun incrementImpression(articleKey: String, seenAt: Long, title: String?, feedTitle: String?)

    @Transaction
    open suspend fun recordImpressions(impressions: List<ListImpressionEntity>) {
        impressions.forEach { impression ->
            if (insertImpressionIfAbsent(impression) == -1L) {
                incrementImpression(
                    articleKey = impression.articleKey,
                    seenAt = impression.lastSeenAt,
                    title = impression.title,
                    feedTitle = impression.feedTitle
                )
            }
        }
    }

    @Query("DELETE FROM interaction_events WHERE articleKey = :articleKey AND type = :type")
    abstract suspend fun deleteInteractions(articleKey: String, type: String)

    @Query("DELETE FROM interaction_events WHERE occurredAt = :occurredAt AND type IN (:types)")
    abstract suspend fun deleteInteractionsAt(occurredAt: Long, types: List<String>)

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM reading_sessions) AS sessionCount,
            (SELECT COUNT(*) FROM list_impressions) AS impressionCount,
            (SELECT COUNT(*) FROM interaction_events) AS interactionCount,
            (SELECT COUNT(*) FROM interest_signals) AS interestSignalCount,
            (
                SELECT MIN(oldest) FROM (
                    SELECT MIN(startedAt) AS oldest FROM reading_sessions
                    UNION ALL SELECT MIN(firstSeenAt) FROM list_impressions
                    UNION ALL SELECT MIN(occurredAt) FROM interaction_events
                    UNION ALL SELECT MIN(readAt) FROM interest_signals
                )
            ) AS since
        """
    )
    abstract fun observeSummary(): Flow<ReadingHistorySummaryRow>

    @Query("SELECT DISTINCT articleUrl FROM reading_sessions WHERE startedAt >= :since AND articleUrl IS NOT NULL")
    abstract suspend fun openedArticleUrls(since: Long): List<String>

    @Query(
        """
        SELECT DISTINCT i.articleUrl FROM list_impressions i
        WHERE i.articleUrl IN (:articleUrls) AND i.seenCount >= :minImpressions
            AND i.lastSeenAt - i.firstSeenAt >= :minSpanMillis
            AND NOT EXISTS (SELECT 1 FROM reading_sessions s WHERE s.articleUrl = i.articleUrl)
        """
    )
    abstract suspend fun ignoredInList(articleUrls: List<String>, minImpressions: Int, minSpanMillis: Long): List<String>

    @Query(
        "SELECT DISTINCT articleUrl FROM interaction_events " +
            "WHERE type = :type AND occurredAt >= :since AND articleUrl IS NOT NULL"
    )
    abstract suspend fun interactedArticleUrls(type: String, since: Long): List<String>

    @Query(
        """
        SELECT title FROM interaction_events
        WHERE feedUrl = :feedUrl AND type = :type AND title IS NOT NULL
        GROUP BY articleKey
        ORDER BY MAX(occurredAt) DESC
        LIMIT :limit
        """
    )
    abstract suspend fun recentInteractionTitles(feedUrl: String, type: String, limit: Int): List<String>

    @Query(
        "SELECT type, COUNT(*) AS count FROM interaction_events " +
            "WHERE occurredAt >= :since AND type IN (:types) GROUP BY type"
    )
    abstract suspend fun interactionCounts(types: List<String>, since: Long): List<InteractionCountRow>

    @Query(
        """
        SELECT s.articleKey AS articleKey, s.articleUrl AS articleUrl, s.feedUrl AS feedUrl, MAX(s.endedAt) AS readAt
        FROM reading_sessions s
        WHERE s.articleUrl IS NOT NULL AND s.startedAt >= :since
            AND NOT EXISTS (SELECT 1 FROM interest_signals i WHERE i.articleKey = s.articleKey)
        GROUP BY s.articleKey
        HAVING SUM(s.activeMillis) >= :minActiveMillis
            OR (MAX(s.maxProgress) >= :minProgress AND SUM(s.activeMillis) >= :minActiveMillisWithProgress)
        ORDER BY readAt DESC, s.articleKey
        LIMIT :limit OFFSET :offset
        """
    )
    abstract suspend fun deepReadsWithoutSignal(
        since: Long,
        minActiveMillis: Long,
        minProgress: Float,
        minActiveMillisWithProgress: Long,
        limit: Int,
        offset: Int
    ): List<DeepReadRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertInterestSignals(signals: List<InterestSignalEntity>)

    @Query("SELECT vector FROM interest_signals WHERE modelId = :modelId ORDER BY readAt DESC LIMIT :limit")
    abstract suspend fun interestVectors(modelId: String, limit: Int): List<ByteArray>

    @Query("SELECT COUNT(*) FROM interest_signals WHERE modelId = :modelId")
    abstract suspend fun interestSignalCount(modelId: String): Int

    @Query("DELETE FROM interest_signals WHERE readAt < :cutoff")
    abstract suspend fun deleteInterestSignalsBefore(cutoff: Long): Int

    @Query("DELETE FROM interest_signals")
    abstract suspend fun clearInterestSignals()

    @Query("SELECT * FROM reading_sessions ORDER BY startedAt")
    abstract suspend fun allSessions(): List<ReadingSessionEntity>

    @Query("SELECT * FROM list_impressions ORDER BY firstSeenAt")
    abstract suspend fun allImpressions(): List<ListImpressionEntity>

    @Query("SELECT * FROM interaction_events ORDER BY occurredAt")
    abstract suspend fun allInteractions(): List<InteractionEventEntity>

    @Query("DELETE FROM reading_sessions WHERE startedAt < :cutoff")
    abstract suspend fun deleteSessionsBefore(cutoff: Long): Int

    @Query("DELETE FROM list_impressions WHERE lastSeenAt < :cutoff")
    abstract suspend fun deleteImpressionsBefore(cutoff: Long): Int

    @Query("DELETE FROM interaction_events WHERE occurredAt < :cutoff")
    abstract suspend fun deleteInteractionsBefore(cutoff: Long): Int

    @Transaction
    open suspend fun pruneBefore(cutoff: Long): Int =
        deleteSessionsBefore(cutoff) + deleteImpressionsBefore(cutoff) + deleteInteractionsBefore(cutoff) +
            deleteInterestSignalsBefore(cutoff)

    @Query("DELETE FROM reading_sessions")
    abstract suspend fun clearSessions()

    @Query("DELETE FROM list_impressions")
    abstract suspend fun clearImpressions()

    @Query("DELETE FROM interaction_events")
    abstract suspend fun clearInteractions()

    @Transaction
    open suspend fun clearAll() {
        clearSessions()
        clearImpressions()
        clearInteractions()
        clearInterestSignals()
    }
}
