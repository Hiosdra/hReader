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

    @Query("SELECT EXISTS(SELECT 1 FROM reading_sessions WHERE articleKey = :articleKey AND startedAt = :startedAt)")
    abstract suspend fun hasSession(articleKey: String, startedAt: Long): Boolean

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM interaction_events
            WHERE articleKey = :articleKey AND type = :type AND occurredAt = :occurredAt
        )
        """
    )
    abstract suspend fun hasInteraction(articleKey: String, type: String, occurredAt: Long): Boolean

    @Query(
        """
        UPDATE list_impressions
        SET firstSeenAt = MIN(firstSeenAt, :firstSeenAt), lastSeenAt = MAX(lastSeenAt, :lastSeenAt),
            seenCount = MAX(seenCount, :seenCount)
        WHERE articleKey = :articleKey
        """
    )
    abstract suspend fun mergeImpression(articleKey: String, firstSeenAt: Long, lastSeenAt: Long, seenCount: Int)

    @Transaction
    open suspend fun importMissing(
        sessions: List<ReadingSessionEntity>,
        impressions: List<ListImpressionEntity>,
        interactions: List<InteractionEventEntity>
    ) {
        sessions.forEach { if (!hasSession(it.articleKey, it.startedAt)) insertSession(it) }
        impressions.forEach {
            if (insertImpressionIfAbsent(it) == -1L) {
                mergeImpression(it.articleKey, it.firstSeenAt, it.lastSeenAt, it.seenCount)
            }
        }
        interactions.forEach {
            if (!hasInteraction(it.articleKey, it.type, it.occurredAt)) insertInteractions(listOf(it))
        }
    }

    @Query("DELETE FROM interaction_events WHERE occurredAt = :occurredAt AND type IN (:types)")
    abstract suspend fun deleteInteractionsAt(occurredAt: Long, types: List<String>)

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM reading_sessions) AS sessionCount,
            (SELECT COUNT(*) FROM list_impressions) AS impressionCount,
            (SELECT COUNT(*) FROM interaction_events) AS interactionCount,
            (
                SELECT MIN(oldest) FROM (
                    SELECT MIN(startedAt) AS oldest FROM reading_sessions
                    UNION ALL SELECT MIN(firstSeenAt) FROM list_impressions
                    UNION ALL SELECT MIN(occurredAt) FROM interaction_events
                )
            ) AS since
        """
    )
    abstract fun observeSummary(): Flow<ReadingHistorySummaryRow>

    @Query("SELECT DISTINCT articleUrl FROM reading_sessions WHERE startedAt >= :since AND articleUrl IS NOT NULL")
    abstract suspend fun openedArticleUrls(since: Long): List<String>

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

    @Query("DELETE FROM interest_signals WHERE readAt < :cutoff")
    abstract suspend fun deleteSignalsBefore(cutoff: Long): Int

    @Transaction
    open suspend fun pruneBefore(cutoff: Long): Int =
        deleteSessionsBefore(cutoff) + deleteImpressionsBefore(cutoff) +
            deleteInteractionsBefore(cutoff) + deleteSignalsBefore(cutoff)

    @Query("DELETE FROM reading_sessions")
    abstract suspend fun clearSessions()

    @Query("DELETE FROM list_impressions")
    abstract suspend fun clearImpressions()

    @Query("DELETE FROM interaction_events")
    abstract suspend fun clearInteractions()

    @Query("DELETE FROM interest_signals")
    abstract suspend fun clearSignals()

    @Transaction
    open suspend fun clearAll() {
        clearSessions()
        clearImpressions()
        clearInteractions()
        clearSignals()
    }
}
