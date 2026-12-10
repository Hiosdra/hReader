package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.history.ReadingHistorySummary
import com.hiosdra.hreader.core.application.history.ReadingSession
import kotlinx.coroutines.flow.Flow
import java.time.Duration
import java.time.Instant

interface ReadingHistoryStore {
    suspend fun recordImpressions(entryIds: Collection<Long>, seenAt: Instant)
    suspend fun recordSession(session: ReadingSession)
    suspend fun recordInteraction(entryId: Long, interaction: ArticleInteraction, occurredAt: Instant)
    suspend fun recordBulkRead(markedAt: Instant, interaction: ArticleInteraction)
    suspend fun forgetBulkRead(markedAt: Instant)
    suspend fun forgetInteraction(entryId: Long, interaction: ArticleInteraction)
    fun observeSummary(): Flow<ReadingHistorySummary>
    suspend fun exportJson(exportedAt: Instant): String
    suspend fun clear()
    suspend fun pruneBefore(cutoff: Instant): Int
    suspend fun openedArticleUrls(since: Instant): Set<String>
    suspend fun ignoredInList(articleUrls: Collection<String>, minImpressions: Int, minSpan: Duration): Set<String>
    suspend fun interactedArticleUrls(interaction: ArticleInteraction, since: Instant): Set<String>
    suspend fun recentInteractionTitles(feedUrl: String, interaction: ArticleInteraction, limit: Int): List<String>
    suspend fun interactionCounts(interactions: Collection<ArticleInteraction>, since: Instant): Map<ArticleInteraction, Int>
}
