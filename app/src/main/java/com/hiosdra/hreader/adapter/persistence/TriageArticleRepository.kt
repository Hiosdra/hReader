package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleTriageDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleTriageEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.TriageItemRow
import com.hiosdra.hreader.core.application.port.out.TriageArticleSource
import com.hiosdra.hreader.core.application.triage.ArticleTriage
import com.hiosdra.hreader.core.application.triage.NoiseReason
import com.hiosdra.hreader.core.application.triage.TriageCandidate
import com.hiosdra.hreader.core.application.triage.TriageFeed
import com.hiosdra.hreader.core.application.triage.TriageItem
import com.hiosdra.hreader.core.application.triage.TriageLabel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

private const val MAX_FEED_ITEMS = 500

internal class TriageArticleRepository(private val dao: ArticleTriageDao) : TriageArticleSource {
    override suspend fun feed(feedId: Long): TriageFeed? =
        dao.getFeed(feedId)?.let { TriageFeed(it.id, it.feedUrl, it.title) }

    override suspend fun keptTitles(feedUrl: String, limit: Int): List<String> = dao.keptTitles(feedUrl, limit)

    override suspend fun pendingCandidates(
        since: Instant,
        modelId: String,
        limit: Int,
        feedUrl: String?
    ): List<TriageCandidate> = dao.getPendingCandidates(since, modelId, limit, feedUrl).mapNotNull { row ->
        TriageCandidate(
            entryId = row.articleId.toLongOrNull() ?: return@mapNotNull null,
            feedUrl = row.feedUrl,
            feedTitle = row.feedTitle.orEmpty(),
            url = row.url.trim(),
            title = row.title,
            preview = row.preview,
            storyAlreadyRead = row.storyAlreadyRead,
            vector = row.vector?.toFloats(),
            currentLabel = row.currentLabel.toLabel(),
            kept = row.kept == true,
            currentScore = row.currentScore
        )
    }

    override suspend fun save(results: List<ArticleTriage>) {
        if (results.isNotEmpty()) dao.upsert(results.map { it.toEntity() })
    }

    override suspend fun saveClassified(results: List<ArticleTriage>) {
        if (results.isNotEmpty()) dao.upsertClassified(results.map { it.toEntity() })
    }

    override fun observeFeed(feedId: Long): Flow<List<TriageItem>> =
        dao.observeFeed(feedId, MAX_FEED_ITEMS).map { rows -> rows.mapNotNull { it.toItem() } }

    override suspend fun deleteOrphans() {
        dao.deleteOrphans()
    }
}

private fun ArticleTriage.toEntity() =
    ArticleTriageEntity(entryId, label.name, noiseReason?.name, interestScore, classifiedAt, kept)

private fun TriageItemRow.toItem(): TriageItem? = TriageItem(
    entryId = articleId.toLongOrNull() ?: return null,
    title = title,
    publishedAt = publishedAt,
    label = label.toLabel(),
    noiseReason = noiseReason?.let { name -> NoiseReason.entries.firstOrNull { it.name == name } },
    interestScore = interestScore,
    kept = keptByUser == true
)

private fun String?.toLabel(): TriageLabel? = this?.let { name -> TriageLabel.entries.firstOrNull { it.name == name } }
