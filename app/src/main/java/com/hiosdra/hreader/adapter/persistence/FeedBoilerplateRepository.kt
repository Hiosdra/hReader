package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.FeedBoilerplateDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleBody
import com.hiosdra.hreader.core.application.content.FEED_BOILERPLATE_SAMPLE_SIZE
import com.hiosdra.hreader.core.application.content.FeedBoilerplate
import com.hiosdra.hreader.core.application.content.extractArticlePreview
import com.hiosdra.hreader.core.application.content.learnFeedBoilerplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

private val LEARNED_BOILERPLATE_LIFETIME: Duration = Duration.ofHours(6)
private const val UNREAD_PREVIEW_REFRESH_LIMIT = 500
private const val PREVIEW_ID_CHUNK = 16

internal interface FeedBoilerplateSource {
    suspend fun forFeed(feedId: Long): FeedBoilerplate
    fun cachedForFeed(feedId: Long): FeedBoilerplate? = null
    suspend fun relearn(articleIdsByFeed: Map<Long, List<String>>)

    object None : FeedBoilerplateSource {
        override suspend fun forFeed(feedId: Long): FeedBoilerplate = FeedBoilerplate.NONE
        override fun cachedForFeed(feedId: Long): FeedBoilerplate = FeedBoilerplate.NONE
        override suspend fun relearn(articleIdsByFeed: Map<Long, List<String>>) = Unit
    }
}

internal class FeedBoilerplateRepository(
    private val dao: FeedBoilerplateDao,
    private val now: () -> Instant = Instant::now
) : FeedBoilerplateSource {
    private val learned = ConcurrentHashMap<Long, LearnedBoilerplate>()
    private val previewsBuiltWith = ConcurrentHashMap<Long, FeedBoilerplate>()

    override fun cachedForFeed(feedId: Long): FeedBoilerplate? {
        val cached = learned[feedId] ?: return null
        return cached.boilerplate.takeIf { cached.learnedAt.plus(LEARNED_BOILERPLATE_LIFETIME).isAfter(now()) }
    }

    override suspend fun forFeed(feedId: Long): FeedBoilerplate {
        cachedForFeed(feedId)?.let { return it }
        return learn(feedId).boilerplate
    }

    override suspend fun relearn(articleIdsByFeed: Map<Long, List<String>>) {
        articleIdsByFeed.forEach { (feedId, articleIds) ->
            val current = learn(feedId)
            val ids = articleIds.toMutableSet()
            if (previewsBuiltWith[feedId] != current.boilerplate) {
                ids.addAll(dao.getUnreadBodyIds(feedId, UNREAD_PREVIEW_REFRESH_LIMIT))
                current.sample.mapTo(ids) { it.id }
            }
            val previews = withContext(Dispatchers.Default) {
                val result = mutableMapOf<String, String>()
                val sample = current.sample.filter { ids.remove(it.id) }
                addPreviews(result, sample, current.boilerplate)
                for (batch in ids.chunked(PREVIEW_ID_CHUNK)) {
                    addPreviews(result, dao.getBodies(batch), current.boilerplate)
                }
                result
            }
            if (previews.isNotEmpty()) dao.setPreviews(previews)
            previewsBuiltWith[feedId] = current.boilerplate
        }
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
