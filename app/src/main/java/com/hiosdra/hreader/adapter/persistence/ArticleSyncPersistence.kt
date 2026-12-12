package com.hiosdra.hreader.adapter.persistence

import android.util.Log
import androidx.room.withTransaction
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleContentDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleRecordDao
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedDao
import com.hiosdra.hreader.adapter.persistence.room.dao.FullSyncSeenDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FullSyncSeenEntity
import com.hiosdra.hreader.core.application.observability.ArticleSyncStats
import com.hiosdra.hreader.core.application.port.out.ArticleImageStore
import com.hiosdra.hreader.core.application.curation.mutes
import com.hiosdra.hreader.core.application.port.out.CredibilityStore
import com.hiosdra.hreader.core.application.port.out.CurationStore
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import com.hiosdra.hreader.core.domain.model.Entry
import kotlinx.coroutines.CancellationException

private const val RECONCILE_BATCH_SIZE = 32
private const val DELETE_CHUNK = 500
private const val TAG = "ArticleSyncPersistence"

internal class ArticleSyncPersistence(
    private val articleRecordDao: ArticleRecordDao,
    private val articleContentDao: ArticleContentDao,
    private val feedDao: FeedDao,
    private val fullSyncSeenDao: FullSyncSeenDao,
    private val db: AppDatabase,
    private val imageStore: ArticleImageStore,
    private val credibilityStore: CredibilityStore,
    private val boilerplate: FeedBoilerplateSource,
    private val curation: CurationStore
) {
    suspend fun clearFullSyncSeenState() = fullSyncSeenDao.deleteAll()

    suspend fun persistPage(entries: List<Entry>, fullSyncRunId: String?): ArticleSyncStats {
        val feeds = entries.associate { it.feed.id to it.feed.toArticleFeedEntity() }.values.toList()
        val mutedIds = mutedArticleIds(entries)
        val result = db.withTransaction {
            feedDao.insertFeeds(feeds.preservingFeedSettings())
            insertArticlesPreservingPendingStatus(entries, mutedIds).also { persistenceResult ->
                if (fullSyncRunId != null) {
                    fullSyncSeenDao.insertAll(
                        entries.map { entry ->
                            FullSyncSeenEntity(fullSyncRunId, entry.id.toString())
                        }
                    )
                }
                persistenceResult.invalidatedEntryIds
                    .chunked(DELETE_CHUNK)
                    .forEach { entryIds -> articleContentDao.deleteArticlesContent(entryIds) }
            }
        }
        for (entryId in result.invalidatedEntryIds) {
            try {
                imageStore.invalidateArticleImages(entryId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Could not invalidate cached assets for entry $entryId: ${error.message}")
            }
        }
        if (result.invalidatedEntryIds.isNotEmpty()) {
            credibilityStore.invalidateForEntries(result.invalidatedEntryIds)
        }
        relearnBoilerplate(result.changedArticles)
        return result.stats
    }

    suspend fun persistBacklogPage(entries: List<Entry>) {
        val now = java.time.Instant.now()
        val feeds = entries.associate { it.feed.id to it.feed.toArticleFeedEntity() }.values.toList()
        val articles = entries.map { entry ->
            entry.toEntity().copy(
                backlogFetchedAt = now,
                readAt = now.takeIf { entry.status == ArticleStatus.READ }
            )
        }
        db.withTransaction {
            feedDao.insertFeeds(feeds.preservingFeedSettings())
            articleRecordDao.insertArticles(articles)
        }
        relearnBoilerplate(articles)
    }

    private suspend fun relearnBoilerplate(articles: List<ArticleEntity>) {
        if (articles.isEmpty()) return
        val articleIdsByFeed = articles.groupBy({ it.feedId }, { it.id })
        try {
            boilerplate.relearn(articleIdsByFeed)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Could not refresh feed boilerplate: ${error.message}")
        }
    }

    suspend fun reconcileFeeds(fetchedFeeds: List<FeedEntity>): Set<Long> {
        db.withTransaction {
            val incoming = fetchedFeeds.preservingFeedSettings()
            val incomingIds = incoming.mapTo(hashSetOf()) { it.id }
            val staleIds = feedDao.getAllIds().filterNot(incomingIds::contains)
            if (incoming.isNotEmpty()) feedDao.insertFeeds(incoming)
            staleIds.chunked(DELETE_CHUNK).forEach { feedIds ->
                articleRecordDao.deleteByFeedIds(feedIds)
                feedDao.deleteByIds(feedIds)
            }
        }
        return fetchedFeeds.mapTo(hashSetOf()) { it.id }
    }

    suspend fun countsForFeedsWithMissingUnread(runId: String): Map<Long, Int> =
        fullSyncSeenDao.countsForFeedsWithMissingUnread(runId).associate { it.feedId to it.seenCount }

    suspend fun finishFullSync(runId: String) = db.withTransaction {
        val stale = fullSyncSeenDao.getSyncedUnreadIdsMissingFrom(runId)
        if (stale.isNotEmpty()) {
            Log.d(TAG, "Dropping ${stale.size} locally unread articles the backend no longer returns")
            stale.chunked(DELETE_CHUNK).forEach { articleRecordDao.deleteByIds(it) }
        }
        fullSyncSeenDao.deleteRun(runId)
    }

    private fun mutedArticleIds(entries: List<Entry>): Set<String> {
        val rules = curation.current().rules
        if (rules.isEmpty()) return emptySet()
        return entries
            .filter { it.status == ArticleStatus.UNREAD && rules.mutes(it.feed.feedUrl, it.title) }
            .mapTo(hashSetOf()) { it.id.toString() }
    }

    private suspend fun insertArticlesPreservingPendingStatus(
        fetchedArticles: List<Entry>,
        mutedIds: Set<String>
    ): PagePersistenceResult {
        val invalidated = mutableListOf<Long>()
        val changed = mutableListOf<ArticleEntity>()
        var stats = ArticleSyncStats()
        for (batch in fetchedArticles.chunked(RECONCILE_BATCH_SIZE)) {
            val result = reconcileBatch(batch, mutedIds)
            stats += result.stats
            invalidated.addAll(result.invalidatedEntryIds)
            changed.addAll(result.changedArticles)
        }
        return PagePersistenceResult(stats, invalidated, changed)
    }

    private suspend fun reconcileBatch(
        fetchedArticles: List<Entry>,
        mutedIds: Set<String>
    ): PagePersistenceResult {
        val existingArticles = articleRecordDao
            .getArticlesImmediate(fetchedArticles.map { it.id.toString() })
            .associateBy { it.id }
        val now = java.time.Instant.now()
        val reconciled = fetchedArticles.map { entry ->
            val local = existingArticles[entry.id.toString()]
            val fetched = entry.toEntity(local)
            val merged = fetched.reconciledWith(local, now)
            fetched to if (local == null && fetched.id in mutedIds) merged.mutedAt(now) else merged
        }
        val changed = reconciled.filter { (fetched, merged) -> existingArticles[fetched.id] != merged }
        val invalidatedEntryIds = reconciled.mapNotNull { (fetched, _) ->
            val local = existingArticles[fetched.id] ?: return@mapNotNull null
            fetched.id.toLongOrNull()?.takeIf {
                local.url != fetched.url ||
                    local.content != fetched.content ||
                    local.enclosures != fetched.enclosures ||
                    local.leadImageUrl != fetched.leadImageUrl ||
                    local.title != fetched.title ||
                    local.author != fetched.author ||
                    local.publishedAt != fetched.publishedAt
            }
        }
        if (changed.isNotEmpty()) articleRecordDao.insertArticles(changed.map { it.second })
        val inserted = changed.count { (fetched, _) -> existingArticles[fetched.id] == null }
        return PagePersistenceResult(
            stats = ArticleSyncStats(
                fetched = fetchedArticles.size,
                unchanged = fetchedArticles.size - changed.size,
                inserted = inserted,
                updated = changed.size - inserted
            ),
            invalidatedEntryIds = invalidatedEntryIds,
            changedArticles = changed.map { it.second }
        )
    }

    private suspend fun List<FeedEntity>.preservingFeedSettings(): List<FeedEntity> {
        val existingSettings = feedDao.getAllFeedsImmediate().associateBy { it.id }
        return map { feed ->
            val existing = existingSettings[feed.id]
            feed.copy(
                preloadAiOverview = existing?.preloadAiOverview ?: feed.preloadAiOverview,
                autoMarkRead = existing?.autoMarkRead ?: feed.autoMarkRead,
                preloadAiArticleSummary = existing?.preloadAiArticleSummary ?: feed.preloadAiArticleSummary
            )
        }
    }

    private fun ArticleEntity.mutedAt(now: java.time.Instant): ArticleEntity =
        copy(status = ArticleStatus.READ, pendingSync = true, readAt = now)

    private data class PagePersistenceResult(
        val stats: ArticleSyncStats,
        val invalidatedEntryIds: List<Long>,
        val changedArticles: List<ArticleEntity>
    )
}
