package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleContentDao
import com.hiosdra.hreader.core.domain.model.FeedContentAssessment
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import java.time.Instant
import androidx.room.withTransaction
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleRecordDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleStatsDao
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedDao
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.domain.model.DiscoveredFeed
import com.hiosdra.hreader.core.domain.model.Feed
import com.hiosdra.hreader.adapter.opml.buildOpml
import com.hiosdra.hreader.adapter.opml.parseOpml
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.core.application.port.out.FeedStore
import com.hiosdra.hreader.core.application.feeds.OpmlImportResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val DELETE_FEED_CHUNK = 500

class FeedRepository(
    private val backend: FeedBackend,
    private val feedDao: FeedDao,
    private val articleStatsDao: ArticleStatsDao,
    private val articleRecordDao: ArticleRecordDao,
    private val articleContentDao: ArticleContentDao,
    private val contentAdvisor: FeedContentAdvisor,
    private val db: AppDatabase
) : FeedStore {
    override suspend fun getCachedFeeds(): List<Feed> = feedDao.getAllFeeds().first().map { it.toFeed() }

    override suspend fun getCachedUnreadCounts(): Map<Long, Int> =
        observeUnreadCounts().first()

    override fun observeUnreadCounts(): Flow<Map<Long, Int>> =
        articleStatsDao.observeUnreadCountsPerFeed().map { counts ->
            counts.associate { it.feedId to it.unreadCount }
        }

    override suspend fun refreshFeeds(): List<Feed> {
        val feeds = backend.getFeeds()
        val incoming = db.withTransaction {
            val existingSettings = feedDao.getAllFeedsImmediate()
                .associateBy { it.id }
            val persistedFeeds = feeds.map { feed ->
                feed.toFeedEntity().withLocalSettings(existingSettings[feed.id])
            }
            val incomingIds = persistedFeeds.mapTo(hashSetOf()) { it.id }
            val staleIds = feedDao.getAllIds().filterNot(incomingIds::contains)
            if (persistedFeeds.isNotEmpty()) feedDao.insertFeeds(persistedFeeds)
            staleIds.chunked(DELETE_FEED_CHUNK).forEach { feedIds ->
                articleRecordDao.deleteByFeedIds(feedIds)
                articleRecordDao.deleteOrphanedSaves()
                feedDao.deleteByIds(feedIds)
            }
            persistedFeeds
        }
        return incoming.map { it.toFeed() }
    }

    override suspend fun getUnreadCounts(): Map<Long, Int> = backend.getUnreadCounts()
    override suspend fun createFeed(url: String) = backend.createFeed(url)
    override suspend fun discoverFeeds(url: String): List<DiscoveredFeed> = backend.discoverFeeds(url)
    override suspend fun verifyConnection(): Int = backend.verifyConnection()

    override suspend fun deleteFeed(feedId: Long) {
        backend.deleteFeed(feedId)
        db.withTransaction {
            articleRecordDao.deleteByFeedId(feedId)
            articleRecordDao.deleteOrphanedSaves()
            feedDao.deleteById(feedId)
        }
    }

    override suspend fun renameFeed(feedId: Long, title: String) {
        backend.renameFeed(feedId, title)
        feedDao.updateTitle(feedId, title)
    }

    override suspend fun setAiOverviewPreloading(feedId: Long, enabled: Boolean) {
        feedDao.updateAiOverviewPreloading(feedId, enabled)
    }

    override suspend fun setAiArticleSummaryPreloading(feedId: Long, enabled: Boolean) {
        feedDao.updateAiArticleSummaryPreloading(feedId, enabled)
    }

    override suspend fun setAutoMarkRead(feedId: Long, enabled: Boolean) {
        feedDao.updateAutoMarkRead(feedId, enabled)
    }

    override suspend fun setContentMode(feedId: Long, mode: FeedContentMode) {
        val feed = feedDao.getFeedById(feedId) ?: return
        if (feed.contentMode == null || feed.contentMode == mode) return
        if (feed.contentMode.usesCrawler() != mode.usesCrawler()) {
            backend.setFullContentFetching(feedId, mode.usesCrawler())
        }
        db.withTransaction {
            feedDao.updateContentMode(feedId, mode, feed.crawlerChangedAtFor(mode, Instant.now()))
            articleContentDao.deleteByFeedId(feedId)
        }
    }

    override suspend fun assessContent(feedId: Long): FeedContentAssessment? = contentAdvisor.assess(feedId)

    override suspend fun exportOpml(title: String): String = buildOpml(getCachedFeeds(), title)

    override suspend fun importOpml(xml: String): OpmlImportResult {
        val parsed = parseOpml(xml)
        if (parsed.isEmpty()) return OpmlImportResult(added = 0, skipped = 0, failed = emptyList())

        val existing = getCachedFeeds().map { it.feedUrl }.toHashSet()
        var added = 0
        var skipped = 0
        val failed = mutableListOf<String>()
        parsed.forEach { feed ->
            if (feed.feedUrl in existing) {
                skipped++
                return@forEach
            }
            try {
                backend.createFeed(feed.feedUrl)
                added++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed += feed.feedUrl
            }
        }
        if (added > 0) {
            runCatching { refreshFeeds() }
                .onFailure { if (it is CancellationException) throw it }
        }
        return OpmlImportResult(added = added, skipped = skipped, failed = failed)
    }
}

private fun FeedEntity.toFeed(): Feed = Feed(
    id = id,
    title = title,
    siteUrl = siteUrl,
    feedUrl = feedUrl,
    preloadAiOverview = preloadAiOverview,
    autoMarkRead = autoMarkRead,
    preloadAiArticleSummary = preloadAiArticleSummary,
    contentMode = contentMode
)

private fun Feed.toFeedEntity(): FeedEntity = FeedEntity(
    id = id,
    title = title,
    siteUrl = siteUrl,
    feedUrl = feedUrl,
    preloadAiOverview = preloadAiOverview,
    autoMarkRead = autoMarkRead,
    preloadAiArticleSummary = preloadAiArticleSummary,
    contentMode = contentMode
)
