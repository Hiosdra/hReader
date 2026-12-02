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
private const val PREVIEW_ID_CHUNK = 500

internal interface FeedBoilerplateSource {
    suspend fun forFeed(feedId: Long): FeedBoilerplate
    suspend fun relearn(articleIdsByFeed: Map<Long, List<String>>)

    object None : FeedBoilerplateSource {
        override suspend fun forFeed(feedId: Long): FeedBoilerplate = FeedBoilerplate.NONE
        override suspend fun relearn(articleIdsByFeed: Map<Long, List<String>>) = Unit
    }
}

internal class FeedBoilerplateRepository(
    private val dao: FeedBoilerplateDao,
    private val now: () -> Instant = Instant::now
) : FeedBoilerplateSource {
    private val learned = ConcurrentHashMap<Long, LearnedBoilerplate>()
    private val previewsBuiltWith = ConcurrentHashMap<Long, FeedBoilerplate>()

    override suspend fun forFeed(feedId: Long): FeedBoilerplate {
        val cached = learned[feedId]
        if (cached != null && cached.learnedAt.plus(LEARNED_BOILERPLATE_LIFETIME).isAfter(now())) {
            return cached.boilerplate
        }
        return learn(feedId).boilerplate
    }

    override suspend fun relearn(articleIdsByFeed: Map<Long, List<String>>) {
        articleIdsByFeed.forEach { (feedId, articleIds) ->
            val current = learn(feedId)
            val targets = if (previewsBuiltWith[feedId] != current.boilerplate) {
                dao.getUnreadBodies(feedId, UNREAD_PREVIEW_REFRESH_LIMIT) + current.sample
            } else {
                current.sample.filter { it.id in articleIds }
            }
            val targetIds = targets.mapTo(hashSetOf()) { it.id }
            val extra = articleIds.filterNot(targetIds::contains)
            val bodies = targets + extra.chunked(PREVIEW_ID_CHUNK).flatMap { dao.getBodies(it) }
            refreshPreviews(bodies.distinctBy { it.id }, current.boilerplate)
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

    private suspend fun refreshPreviews(bodies: List<ArticleBody>, boilerplate: FeedBoilerplate) {
        if (bodies.isEmpty()) return
        val previews = withContext(Dispatchers.Default) {
            bodies.associate { body -> body.id to extractArticlePreview(body.content, boilerplate).orEmpty() }
        }
        dao.setPreviews(previews)
    }

    private data class LearnedBoilerplate(val boilerplate: FeedBoilerplate, val learnedAt: Instant)

    private data class LearnedSample(val boilerplate: FeedBoilerplate, val sample: List<ArticleBody>)
}
