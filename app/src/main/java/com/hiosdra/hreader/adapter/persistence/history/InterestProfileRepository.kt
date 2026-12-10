package com.hiosdra.hreader.adapter.persistence.history

import com.hiosdra.hreader.adapter.persistence.history.room.DeepReadRow
import com.hiosdra.hreader.adapter.persistence.history.room.InterestSignalEntity
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingHistoryDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleStoryDao
import com.hiosdra.hreader.adapter.persistence.toFloats
import com.hiosdra.hreader.core.application.port.out.InterestProfileStore
import com.hiosdra.hreader.core.application.story.StoryCandidate
import java.time.Duration
import java.time.Instant

private val DEEP_READ_ACTIVE_TIME: Duration = Duration.ofSeconds(45)
private val DEEP_READ_ACTIVE_TIME_WITH_PROGRESS: Duration = Duration.ofSeconds(15)
private const val DEEP_READ_PROGRESS = 0.6f
private const val DEEP_READ_PAGE_SIZE = 500
private const val MAX_DEEP_READ_PAGES = 20
private const val MAX_SIGNALS = 1000
private const val SQLITE_CHUNK = 500

class InterestProfileRepository(
    private val history: ReadingHistoryDao,
    private val stories: ArticleStoryDao
) : InterestProfileStore {
    override suspend fun deepReadsMissingEmbedding(since: Instant, modelId: String, limit: Int): List<StoryCandidate> {
        val reads = deepReadsWithoutSignal(since)
        if (reads.isEmpty()) return emptyList()
        val wanted = reads.mapNotNullTo(mutableSetOf()) { read -> read.feedUrl?.let { it to read.articleUrl } }
        return reads.map { it.articleUrl }.distinct().chunked(SQLITE_CHUNK)
            .flatMap { stories.getArticlesForUrlsMissingEmbedding(it, modelId) }
            .filter { (it.feedUrl to it.url.trim()) in wanted }
            .distinctBy { it.articleId }
            .take(limit)
            .mapNotNull { row ->
                val entryId = row.articleId.toLongOrNull() ?: return@mapNotNull null
                StoryCandidate(entryId, row.feedUrl, row.title, row.preview, row.publishedAt)
            }
    }

    override suspend fun captureDeepReads(since: Instant, modelId: String): Int {
        val reads = deepReadsWithoutSignal(since)
        if (reads.isEmpty()) return 0
        val vectors = reads.map { it.articleUrl }.distinct().chunked(SQLITE_CHUNK)
            .flatMap { stories.getEmbeddingsForUrls(it, modelId) }
            .associateBy { it.feedUrl to it.url.trim() }
        val signals = reads.mapNotNull { read ->
            val feedUrl = read.feedUrl ?: return@mapNotNull null
            val embedding = vectors[feedUrl to read.articleUrl] ?: return@mapNotNull null
            InterestSignalEntity(read.articleKey, read.articleUrl, feedUrl, embedding.vector, modelId, read.readAt)
        }
        if (signals.isNotEmpty()) history.insertInterestSignals(signals)
        return signals.size
    }

    override suspend fun signals(modelId: String): List<FloatArray> =
        history.interestVectors(modelId, MAX_SIGNALS).map { it.toFloats() }

    override suspend fun signalCount(modelId: String): Int = history.interestSignalCount(modelId)

    private suspend fun deepReadsWithoutSignal(since: Instant): List<DeepReadRow> {
        val reads = mutableListOf<DeepReadRow>()
        repeat(MAX_DEEP_READ_PAGES) { page ->
            val rows = history.deepReadsWithoutSignal(
                since = since.toEpochMilli(),
                minActiveMillis = DEEP_READ_ACTIVE_TIME.toMillis(),
                minProgress = DEEP_READ_PROGRESS,
                minActiveMillisWithProgress = DEEP_READ_ACTIVE_TIME_WITH_PROGRESS.toMillis(),
                limit = DEEP_READ_PAGE_SIZE,
                offset = page * DEEP_READ_PAGE_SIZE
            )
            reads += rows
            if (rows.size < DEEP_READ_PAGE_SIZE) return reads
        }
        return reads
    }
}
