package com.hiosdra.hreader.adapter.persistence

import android.util.Log
import androidx.room.withTransaction
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleContentDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleRecordDao
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedDao
import com.hiosdra.hreader.adapter.persistence.room.dao.SyncStagingDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.StagedArticle
import com.hiosdra.hreader.adapter.persistence.room.entity.SyncRun
import com.hiosdra.hreader.core.application.content.FeedBoilerplate
import com.hiosdra.hreader.core.application.curation.mutes
import com.hiosdra.hreader.core.application.exception.IncompleteSyncException
import com.hiosdra.hreader.core.application.exception.StaleSyncSessionException
import com.hiosdra.hreader.core.application.observability.ArticleSyncStats
import com.hiosdra.hreader.core.application.port.out.ArticleImageStore
import com.hiosdra.hreader.core.application.port.out.CredibilityStore
import com.hiosdra.hreader.core.application.port.out.CurationStore
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import com.hiosdra.hreader.core.domain.model.Entry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val RECONCILE_BATCH_SIZE = 200
private const val PARALLEL_MAP_THRESHOLD = 32
private const val PARALLEL_MAP_CHUNK = 25
private const val DELETE_CHUNK = 500
private const val TAG = "ArticleSyncPersistence"

internal class ArticleSyncPersistence(
    private val articleRecordDao: ArticleRecordDao,
    private val articleContentDao: ArticleContentDao,
    private val feedDao: FeedDao,
    private val stagingDao: SyncStagingDao,
    private val db: AppDatabase,
    private val imageStore: ArticleImageStore,
    private val credibilityStore: CredibilityStore,
    private val boilerplate: FeedBoilerplateSource,
    private val curation: CurationStore,
    private val backgroundScope: CoroutineScope? = null
) {
    suspend fun startRun(runId: String) = db.withTransaction {
        stagingDao.clearArticles()
        stagingDao.start(SyncRun(runId))
    }

    suspend fun canResume(runId: String) = stagingDao.isCurrent(runId)

    private suspend fun requireCurrent(runId: String) {
        if (!stagingDao.isCurrent(runId)) throw StaleSyncSessionException()
    }

    suspend fun stagePage(entries: List<Entry>, runId: String): ArticleSyncStats {
        val mutedIds = mutedArticleIds(entries)
        val local = HashMap<String, ArticleEntity>(entries.size)
        for (batch in entries.chunked(RECONCILE_BATCH_SIZE)) {
            articleRecordDao.getArticlesImmediate(batch.map { it.id.toString() }).forEach {
                local[it.id] = it
            }
        }
        val rows = if (entries.size >= PARALLEL_MAP_THRESHOLD) {
            coroutineScope {
                entries.chunked(PARALLEL_MAP_CHUNK).map { chunk ->
                    async(Dispatchers.Default) {
                        chunk.map { entry -> mapToStaged(entry, local, mutedIds) }
                    }
                }.awaitAll().flatten()
            }
        } else {
            entries.map { entry -> mapToStaged(entry, local, mutedIds) }
        }
        db.withTransaction {
            requireCurrent(runId)
            stagingDao.insertAll(rows)
        }
        return ArticleSyncStats(fetched = entries.size)
    }

    private fun mapToStaged(
        entry: Entry,
        local: Map<String, ArticleEntity>,
        mutedIds: Set<String>
    ): StagedArticle {
        val id = entry.id.toString()
        val cachedBoilerplate = boilerplate.cachedForFeed(entry.feed.id) ?: FeedBoilerplate.NONE
        return StagedArticle(entry.toEntity(local[id], cachedBoilerplate), id in mutedIds)
    }

    suspend fun publish(
        runId: String,
        feeds: List<FeedEntity>,
        unreadCounts: Map<Long, Int>?,
        checkSession: () -> Unit
    ): PublishedSync {
        val invalidated = mutableListOf<Long>()
        val changed = mutableMapOf<Long, MutableList<String>>()
        val published = db.withTransaction {
            requireCurrent(runId)
            checkSession()
            val counts = stagingDao.counts().associateBy { it.feedId }
            val active = feeds.mapTo(hashSetOf()) { it.id }
            if (!active.containsAll(counts.keys)) {
                throw IncompleteSyncException("Synced articles refer to missing subscriptions")
            }
            if (unreadCounts != null && unreadCounts.any { (id, count) -> count > (counts[id]?.seenCount ?: 0) }) {
                throw IncompleteSyncException("Unread feed counts exceed the entries received during full sync")
            }
            feedDao.insertFeeds(feeds.preservingFeedSettings())
            val removed = feedDao.getAllIds().toSet() - active - stagingDao.pendingFeedIds().toSet()
            for (ids in removed.chunked(DELETE_CHUNK)) {
                articleRecordDao.deleteByFeedIds(ids)
                feedDao.deleteByIds(ids)
            }
            var stats = ArticleSyncStats()
            var after = ""
            while (true) {
                val batch = stagingDao.batch(after, RECONCILE_BATCH_SIZE)
                if (batch.isEmpty()) break
                val result = reconcileBatch(batch)
                stats += result.stats
                invalidated.addAll(result.invalidatedEntryIds)
                result.changedArticles.forEach { changed.getOrPut(it.feedId) { mutableListOf() }.add(it.id) }
                after = batch.last().article.id
            }
            invalidated.chunked(DELETE_CHUNK).forEach { articleContentDao.deleteArticlesContent(it) }
            if (unreadCounts != null) stagingDao.pruneMissingUnread()
            stagingDao.deleteAll()
            checkSession()
            PublishedSync(stats, active, counts.mapValues { it.value.latest })
        }
        for (entryId in invalidated) {
            checkSession()
            try {
                imageStore.invalidateArticleImages(entryId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Could not invalidate cached assets for entry $entryId: ${error.message}")
            }
        }
        checkSession()
        if (invalidated.isNotEmpty()) {
            try {
                credibilityStore.invalidateForEntries(invalidated)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Could not invalidate cached credibility: ${error.message}")
            }
        }
        scheduleOrRunRelearnBoilerplate(changed)
        return published
    }

    data class PublishedSync(
        val stats: ArticleSyncStats,
        val activeFeedIds: Set<Long>,
        val latestByFeed: Map<Long, Long>
    )

    suspend fun persistBacklogPage(entries: List<Entry>) {
        val now = java.time.Instant.now()
        val feeds = entries.associate { it.feed.id to it.feed.toArticleFeedEntity() }.values.toList()
        val articles = entries.map { entry ->
            val cachedBoilerplate = boilerplate.cachedForFeed(entry.feed.id) ?: FeedBoilerplate.NONE
            entry.toEntity(boilerplate = cachedBoilerplate).copy(
                backlogFetchedAt = now,
                readAt = now.takeIf { entry.status == ArticleStatus.READ }
            )
        }
        db.withTransaction {
            feedDao.insertFeeds(feeds.preservingFeedSettings())
            articleRecordDao.insertArticles(articles)
        }
        scheduleOrRunRelearnBoilerplate(articles.groupBy({ it.feedId }, { it.id }))
    }

    private suspend fun scheduleOrRunRelearnBoilerplate(articleIdsByFeed: Map<Long, List<String>>) {
        if (articleIdsByFeed.isEmpty()) return
        val scope = backgroundScope
        if (scope != null) {
            scope.launch(Dispatchers.Default) {
                relearnBoilerplate(articleIdsByFeed)
            }
            return
        }
        relearnBoilerplate(articleIdsByFeed)
    }

    private suspend fun relearnBoilerplate(articleIdsByFeed: Map<Long, List<String>>) {
        if (articleIdsByFeed.isEmpty()) return
        try {
            boilerplate.relearn(articleIdsByFeed)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Could not refresh feed boilerplate: ${error.message}")
        }
    }

    private fun mutedArticleIds(entries: List<Entry>): Set<String> {
        val rules = curation.current().rules
        if (rules.isEmpty()) return emptySet()
        return entries
            .filter { it.status == ArticleStatus.UNREAD && rules.mutes(it.feed.feedUrl, it.title) }
            .mapTo(hashSetOf()) { it.id.toString() }
    }

    private suspend fun reconcileBatch(fetchedArticles: List<StagedArticle>): PagePersistenceResult {
        val existingArticles = articleRecordDao
            .getArticlesImmediate(fetchedArticles.map { it.article.id })
            .associateBy { it.id }
        val now = java.time.Instant.now()
        val reconciled = fetchedArticles.map { (fetched, muted) ->
            val local = existingArticles[fetched.id]
            val merged = fetched.reconciledWith(local, now)
            fetched to if (local == null && muted) merged.muted() else merged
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
        return map { feed -> feed.withLocalSettings(existingSettings[feed.id]) }
    }

    private fun ArticleEntity.muted(): ArticleEntity =
        copy(status = ArticleStatus.READ, pendingSync = true, readAt = publishedAt)

    private data class PagePersistenceResult(
        val stats: ArticleSyncStats,
        val invalidatedEntryIds: List<Long>,
        val changedArticles: List<ArticleEntity>
    )
}
