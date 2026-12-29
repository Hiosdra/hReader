package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.history.ReadingHistorySummary
import com.hiosdra.hreader.core.application.history.ReadingSession
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface ReadingHistoryStore {
    suspend fun recordImpressions(entryIds: Collection<Long>, seenAt: Instant)
    suspend fun recordSession(session: ReadingSession)
    suspend fun recordInteraction(entryId: Long, interaction: ArticleInteraction, occurredAt: Instant)
    suspend fun recordInteractions(entryIds: Set<Long>, interaction: ArticleInteraction, occurredAt: Instant) {
        entryIds.forEach { recordInteraction(it, interaction, occurredAt) }
    }
    suspend fun recordBulkRead(markedAt: Instant, interaction: ArticleInteraction)
    suspend fun forgetBulkRead(markedAt: Instant)
    fun observeSummary(): Flow<ReadingHistorySummary>
    suspend fun exportJson(exportedAt: Instant): String
    suspend fun importJson(json: String, cutoff: Instant)
    suspend fun clear()
    suspend fun pruneBefore(cutoff: Instant): Int
    suspend fun openedArticleUrls(since: Instant): Set<String>
}
