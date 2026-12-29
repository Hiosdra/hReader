package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.FeedBoilerplateDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleBody
import com.hiosdra.hreader.core.application.content.FEED_BOILERPLATE_SAMPLE_SIZE
import com.hiosdra.hreader.core.application.content.FeedBoilerplate
import com.hiosdra.hreader.core.application.content.extractArticlePreview
import com.hiosdra.hreader.core.application.content.learnFeedBoilerplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

private val LEARNED_BOILERPLATE_LIFETIME: Duration = Duration.ofHours(6)
private const val UNREAD_PREVIEW_REFRESH_LIMIT = 500
private const val PREVIEW_ID_CHUNK = 200
private const val MAX_PARALLEL_FEED_LEARNING = 4

internal interface FeedBoilerplateSource {
    suspend fun forFeed(feedId: Long): FeedBoilerplate
    fun cachedForFeed(feedId: Long): FeedBoilerplate? = null
    fun hasNonEmptyCachedBoilerplate(): Boolean = false
    suspend fun relearn(articleIdsByFeed: Map<Long, List<String>>)

    object None : FeedBoilerplateSource {
        override suspend fun forFeed(feedId: Long): FeedBoilerplate = FeedBoilerplate.NONE
        override fun cachedForFeed(feedId: Long): FeedBoilerplate = FeedBoilerplate.NONE
        override fun hasNonEmptyCachedBoilerplate(): Boolean = false
        override suspend fun relearn(articleIdsByFeed: Map<Long, List<String>>) = Unit
    }
}

internal class FeedBoilerplateRepository(
    private val dao: FeedBoilerplateDao,
    private val now: () -> Instant = Instant::now
) : FeedBoilerplateSource {
    private val learned = ConcurrentHashMap<Long, LearnedBoilerplate>()
    private val previewsBuiltWith = ConcurrentHashMap<Long, FeedBoilerplate>()
    private val relearnMutex = Mutex()

    override fun cachedForFeed(feedId: Long): FeedBoilerplate? {
        val cached = learned[feedId] ?: return null
        return cached.boilerplate.takeIf { cached.learnedAt.plus(LEARNED_BOILERPLATE_LIFETIME).isAfter(now()) }
    }

    override fun hasNonEmptyCachedBoilerplate(): Boolean =
        learned.values.any { !it.boilerplate.isEmpty }

    override suspend fun forFeed(feedId: Long): FeedBoilerplate {
        cachedForFeed(feedId)?.let { return it }
        return learn(feedId).boilerplate
    }

    override suspend fun relearn(articleIdsByFeed: Map<Long, List<String>>) = relearnMutex.withLock {
        if (articleIdsByFeed.isEmpty()) return@withLock
        val limiter = Semaphore(MAX_PARALLEL_FEED_LEARNING)
        val allPreviews = coroutineScope {
            articleIdsByFeed.entries.map { (feedId, articleIds) ->
                async(Dispatchers.Default) {
                    limiter.withPermit { computePreviewsForFeed(feedId, articleIds) }
                }
            }.awaitAll()
        }
        val mergedPreviews = HashMap<String, String>()
        allPreviews.forEach { mergedPreviews.putAll(it) }
        if (mergedPreviews.isNotEmpty()) dao.setPreviews(mergedPreviews)
    }

    private suspend fun computePreviewsForFeed(
        feedId: Long,
        articleIds: List<String>
    ): Map<String, String> {
        val current = learn(feedId)
        val previous = previewsBuiltWith[feedId]
        if (current.boilerplate.isEmpty && (previous == null || previous.isEmpty)) {
            previewsBuiltWith[feedId] = FeedBoilerplate.NONE
            return emptyMap()
        }
        val ids = articleIds.toMutableSet()
        if (previous != current.boilerplate) {
            ids.addAll(dao.getUnreadBodyIds(feedId, UNREAD_PREVIEW_REFRESH_LIMIT))
            current.sample.mapTo(ids) { it.id }
        }
        val result = HashMap<String, String>(ids.size)
        val sample = current.sample.filter { ids.remove(it.id) }
        addPreviews(result, sample, current.boilerplate)
        for (batch in ids.chunked(PREVIEW_ID_CHUNK)) {
            addPreviews(result, dao.getBodies(batch), current.boilerplate)
        }
        previewsBuiltWith[feedId] = current.boilerplate
        return result
    }

    private suspend fun learn(feedId: Long): LearnedSample {
        val sample = dao.getRecentBodies(feedId, FEED_BOILERPLATE_SAMPLE_SIZE)
        val boilerplate = withContext(Dispatchers.Default) {
            learnFeedBoilerplate(sample.mapNotNull { it.content })
        }
        learned[feedId] = LearnedBoilerplate(boilerplate, now())
        return LearnedSample(boilerplate, sample)
    }

    private fun addPreviews(
        previews: MutableMap<String, String>,
        bodies: List<ArticleBody>,
        boilerplate: FeedBoilerplate
    ) {
        for (body in bodies) {
            previews[body.id] = extractArticlePreview(body.content, boilerplate).orEmpty()
        }
    }

    private data class LearnedBoilerplate(val boilerplate: FeedBoilerplate, val learnedAt: Instant)

    private data class LearnedSample(val boilerplate: FeedBoilerplate, val sample: List<ArticleBody>)
}
