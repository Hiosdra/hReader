package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleRecordDao
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedDao
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.application.content.FeedContentSample
import com.hiosdra.hreader.core.application.content.assessFeedContent
import com.hiosdra.hreader.core.domain.model.FeedContentAssessment
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

internal fun interface FeedContentPolicy {
    suspend fun prefersFeedContent(feedId: Long): Boolean
}

class FeedContentAdvisor(
    private val feedDao: FeedDao,
    private val articleRecordDao: ArticleRecordDao
) : FeedContentPolicy {
    private val automaticChoices = ConcurrentHashMap<Long, AutomaticChoice>()

    internal fun clear() = automaticChoices.clear()

    override suspend fun prefersFeedContent(feedId: Long): Boolean {
        val feed = feedDao.getFeedById(feedId) ?: return false
        return when (feed.contentMode) {
            FeedContentMode.FEED_ONLY -> true
            FeedContentMode.AUTOMATIC -> automaticallyPrefersFeed(feed)
            FeedContentMode.FULL_ARTICLE, null -> false
        }
    }

    suspend fun assess(feedId: Long): FeedContentAssessment? = feedDao.getFeedById(feedId)?.let { assess(it) }

    private suspend fun automaticallyPrefersFeed(feed: FeedEntity): Boolean {
        automaticChoices[feed.id]
            ?.takeIf { it.madeAt.plus(CHOICE_LIFETIME).isAfter(Instant.now()) }
            ?.let { return it.prefersFeed }
        return assess(feed)?.recommendedMode == FeedContentMode.FEED_ONLY
    }

    private suspend fun assess(feed: FeedEntity): FeedContentAssessment? {
        if (feed.contentMode == null) return null
        val samples = samplesWithOriginalFeedContent(feed)
        val assessment = withContext(Dispatchers.Default) { assessFeedContent(samples) }
        automaticChoices[feed.id] = AutomaticChoice(
            prefersFeed = assessment?.recommendedMode == FeedContentMode.FEED_ONLY,
            madeAt = Instant.now()
        )
        return assessment
    }

    private suspend fun samplesWithOriginalFeedContent(feed: FeedEntity): List<FeedContentSample> {
        val crawling = feed.contentMode == FeedContentMode.FULL_ARTICLE
        val changedAt = feed.crawlerChangedAt
        if (crawling && changedAt == null) return emptyList()
        return articleRecordDao.getContentSamples(
            feedId = feed.id,
            from = if (crawling) Instant.EPOCH else changedAt ?: Instant.EPOCH,
            until = if (crawling) requireNotNull(changedAt) else LATEST_PUBLICATION,
            limit = MAX_SAMPLES
        )
    }

    private data class AutomaticChoice(val prefersFeed: Boolean, val madeAt: Instant)

    private companion object {
        const val MAX_SAMPLES = 8
        val CHOICE_LIFETIME: Duration = Duration.ofMinutes(10)
        val LATEST_PUBLICATION: Instant = Instant.ofEpochMilli(Long.MAX_VALUE)
    }
}
