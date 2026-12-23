package com.hiosdra.hreader.adapter.persistence.history.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ReadingHistoryDao {
    @Query("""
        SELECT * FROM reading_sessions WHERE endedAt >= :since AND maxProgress >= 0.65
        AND activeMillis >= 20000 ORDER BY endedAt DESC LIMIT 100
    """)
    abstract suspend fun recentDeepReads(since: Long): List<ReadingSessionEntity>

    @Query("""
        SELECT * FROM interaction_events WHERE type IN (:types) AND occurredAt >= :since
        ORDER BY occurredAt DESC, id DESC LIMIT :limit
    """)
    abstract suspend fun recentChoices(types: List<String>, since: Long, limit: Int = 400): List<InteractionEventEntity>

    @Query("""
        SELECT DISTINCT feedUrl, articleUrl FROM interaction_events
        WHERE type = :type AND occurredAt >= :since AND feedUrl IS NOT NULL AND articleUrl IS NOT NULL
    """)
    abstract suspend fun interactionIdentities(type: String, since: Long): List<InteractionIdentity>

    @Query("""
        SELECT DISTINCT feedUrl, articleUrl FROM interaction_events
        WHERE id IN (
            SELECT MAX(id) FROM interaction_events
            WHERE type IN (:choices) AND occurredAt >= :since GROUP BY articleKey
        ) AND type IN (:types) AND feedUrl IS NOT NULL AND articleUrl IS NOT NULL
    """)
    abstract suspend fun latestChoiceIdentities(
        choices: List<String>,
        types: List<String>,
        since: Long
    ): List<InteractionIdentity>

    @Query("""
        SELECT i.entryId, i.articleUrl, i.title, i.feedUrl, i.lastSeenAt AS at
        FROM list_impressions i
        WHERE i.lastSeenAt >= :since AND i.feedUrl IS NOT NULL AND i.articleUrl IS NOT NULL
          AND NOT EXISTS (
              SELECT 1 FROM reading_sessions s WHERE s.articleKey = i.articleKey
              AND (s.source = :openedDirectly OR s.activeMillis >= :engagedMillis)
          )
          AND NOT EXISTS (
              SELECT 1 FROM interaction_events e WHERE e.articleKey = i.articleKey AND e.type NOT IN (:readMarks)
          )
          AND (i.lastSeenAt <= :settledBefore OR EXISTS (
              SELECT 1 FROM interaction_events e WHERE e.articleKey = i.articleKey AND e.type IN (:readMarks)
          ))
        ORDER BY i.lastSeenAt DESC LIMIT :limit
    """)
    abstract suspend fun skippedImpressions(
        since: Long,
        settledBefore: Long,
        readMarks: List<String>,
        openedDirectly: String,
        engagedMillis: Long,
        limit: Int
    ): List<GlanceRow>

    @Query("""
        SELECT entryId, articleUrl, title, feedUrl, MAX(endedAt) AS at FROM reading_sessions
        WHERE endedAt >= :since AND activeMillis >= :engagedMillis
          AND feedUrl IS NOT NULL AND articleUrl IS NOT NULL
        GROUP BY articleKey ORDER BY at DESC LIMIT :limit
    """)
    abstract suspend fun engagedArticles(since: Long, engagedMillis: Long, limit: Int): List<GlanceRow>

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
