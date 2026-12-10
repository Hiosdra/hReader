package com.hiosdra.hreader.adapter.persistence.history

import com.hiosdra.hreader.adapter.persistence.history.room.InteractionEventEntity
import com.hiosdra.hreader.adapter.persistence.history.room.ListImpressionEntity
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingHistoryDao
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingHistorySummaryRow
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingSessionEntity
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleHistorySourceDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleHistorySource
import com.hiosdra.hreader.core.application.content.articleWordCount
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.history.ReadingHistorySummary
import com.hiosdra.hreader.core.application.history.ReadingSession
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Duration
import java.time.Instant

private val BULK_READ_INTERACTIONS = listOf(
    ArticleInteraction.MARKED_READ_IN_BULK.name,
    ArticleInteraction.MARKED_READ_UP_TO.name
)

class ReadingHistoryRepository(
    private val history: ReadingHistoryDao,
    private val articles: ArticleHistorySourceDao,
    private val exporter: ReadingHistoryJsonExporter = ReadingHistoryJsonExporter()
) : ReadingHistoryStore {
    override suspend fun recordImpressions(entryIds: Collection<Long>, seenAt: Instant) {
        val seenAtMillis = seenAt.toEpochMilli()
        val impressions = sourcesFor(entryIds).map { source ->
            ListImpressionEntity(
                articleKey = source.articleKey(),
                entryId = source.entryId(),
                articleUrl = source.urlOrNull(),
                title = source.title,
                feedUrl = source.feedUrl,
                feedTitle = source.feedTitle,
                publishedAt = source.publishedAt.toEpochMilli(),
                firstSeenAt = seenAtMillis,
                lastSeenAt = seenAtMillis,
                seenCount = 1
            )
        }
        if (impressions.isNotEmpty()) history.recordImpressions(impressions)
    }

    override suspend fun recordSession(session: ReadingSession) {
        val source = sourcesFor(listOf(session.entryId)).firstOrNull()
        val content = articles.getBestContent(session.entryId, session.entryId.toString())
        history.saveSession(
            ReadingSessionEntity(
                articleKey = source?.articleKey() ?: entryKey(session.entryId),
                entryId = session.entryId,
                articleUrl = source?.urlOrNull(),
                title = source?.title,
                feedUrl = source?.feedUrl,
                feedTitle = source?.feedTitle,
                publishedAt = source?.publishedAt?.toEpochMilli(),
                wordCount = articleWordCount(content),
                source = session.source.name,
                startedAt = session.startedAt.toEpochMilli(),
                endedAt = session.endedAt.toEpochMilli(),
                activeMillis = session.activeDuration.toMillis(),
                startProgress = session.startProgress,
                maxProgress = session.maxProgress,
                endProgress = session.endProgress
            )
        )
    }

    override suspend fun recordInteraction(
        entryId: Long,
        interaction: ArticleInteraction,
        occurredAt: Instant
    ) {
        val source = sourcesFor(listOf(entryId)).firstOrNull()
        history.insertInteractions(
            listOf(
                source?.toInteraction(interaction, occurredAt) ?: InteractionEventEntity(
                    articleKey = entryKey(entryId),
                    entryId = entryId,
                    articleUrl = null,
                    title = null,
                    feedUrl = null,
                    feedTitle = null,
                    type = interaction.name,
                    occurredAt = occurredAt.toEpochMilli()
                )
            )
        )
    }

    override suspend fun recordBulkRead(markedAt: Instant, interaction: ArticleInteraction) {
        val events = articles.getSourcesReadAt(markedAt).map { it.toInteraction(interaction, markedAt) }
        if (events.isNotEmpty()) history.insertInteractions(events)
    }

    override suspend fun forgetBulkRead(markedAt: Instant) {
        history.deleteInteractionsAt(markedAt.toEpochMilli(), BULK_READ_INTERACTIONS)
    }

    override suspend fun forgetInteraction(entryId: Long, interaction: ArticleInteraction) {
        val articleKey = sourcesFor(listOf(entryId)).firstOrNull()?.articleKey() ?: entryKey(entryId)
        history.deleteInteractions(articleKey, interaction.name)
    }

    override fun observeSummary(): Flow<ReadingHistorySummary> = history.observeSummary().map { it.toSummary() }

    override suspend fun exportJson(exportedAt: Instant): String = exporter.export(
        exportedAt = exportedAt,
        sessions = history.allSessions(),
        impressions = history.allImpressions(),
        interactions = history.allInteractions()
    )

    override suspend fun clear() = history.clearAll()

    override suspend fun pruneBefore(cutoff: Instant): Int = history.pruneBefore(cutoff.toEpochMilli())

    override suspend fun openedArticleUrls(since: Instant): Set<String> =
        history.openedArticleUrls(since.toEpochMilli()).toSet()

    override suspend fun ignoredInList(articleUrls: Collection<String>, minImpressions: Int, minSpan: Duration): Set<String> =
        articleUrls.map(String::trim).filter(String::isNotEmpty).distinct()
            .chunked(SQLITE_VARIABLE_CHUNK)
            .flatMap { history.ignoredInList(it, minImpressions, minSpan.toMillis()) }
            .toSet()

    override suspend fun interactedArticleUrls(interaction: ArticleInteraction, since: Instant): Set<String> =
        history.interactedArticleUrls(interaction.name, since.toEpochMilli()).toSet()

    override suspend fun recentInteractionTitles(
        feedUrl: String,
        interaction: ArticleInteraction,
        limit: Int
    ): List<String> = history.recentInteractionTitles(feedUrl, interaction.name, limit)

    override suspend fun interactionCounts(
        interactions: Collection<ArticleInteraction>,
        since: Instant
    ): Map<ArticleInteraction, Int> {
        if (interactions.isEmpty()) return emptyMap()
        val counts = history.interactionCounts(interactions.map { it.name }, since.toEpochMilli())
            .associate { it.type to it.count }
        return interactions.associateWith { counts[it.name] ?: 0 }
    }

    private suspend fun sourcesFor(entryIds: Collection<Long>): List<ArticleHistorySource> =
        entryIds.map(Long::toString).chunked(SQLITE_VARIABLE_CHUNK).flatMap { articles.getSources(it) }

    private fun ArticleHistorySource.toInteraction(
        interaction: ArticleInteraction,
        occurredAt: Instant
    ) = InteractionEventEntity(
        articleKey = articleKey(),
        entryId = entryId(),
        articleUrl = urlOrNull(),
        title = title,
        feedUrl = feedUrl,
        feedTitle = feedTitle,
        type = interaction.name,
        occurredAt = occurredAt.toEpochMilli()
    )

    private fun ArticleHistorySource.entryId(): Long = articleId.toLongOrNull() ?: 0L

    private fun ArticleHistorySource.urlOrNull(): String? = url.trim().takeIf { it.isNotEmpty() }

    private fun ArticleHistorySource.articleKey(): String {
        val url = urlOrNull() ?: return entryKey(entryId())
        return feedUrl?.let { "$it|$url" } ?: url
    }

    private fun entryKey(entryId: Long): String = "entry:$entryId"

    private fun ReadingHistorySummaryRow.toSummary() = ReadingHistorySummary(
        sessionCount = sessionCount,
        impressionCount = impressionCount,
        interactionCount = interactionCount,
        interestSignalCount = interestSignalCount,
        since = since?.let(Instant::ofEpochMilli)
    )

    private companion object {
        const val SQLITE_VARIABLE_CHUNK = 500
    }
}
