package com.hiosdra.hreader.adapter.persistence

import android.database.SQLException
import com.hiosdra.hreader.core.application.exception.IncompleteSyncException
import com.hiosdra.hreader.core.application.exception.StaleSyncSessionException
import com.hiosdra.hreader.core.application.observability.SyncPerformanceOperation
import com.hiosdra.hreader.core.application.port.out.BackendIdentity
import com.hiosdra.hreader.core.application.port.out.ENTRIES_PAGE_LIMIT
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.core.application.port.out.ArticleSyncStore
import com.hiosdra.hreader.core.application.port.out.SyncPerformanceTracker
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import com.hiosdra.hreader.core.application.sync.ArticleSyncResult
import com.hiosdra.hreader.core.application.sync.ArticleSyncCoordinator
import com.hiosdra.hreader.core.application.sync.ArticleSyncRunResult
import com.hiosdra.hreader.core.application.sync.SyncCheckpointMode
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import com.hiosdra.hreader.core.domain.model.Feed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ArticleSyncEngine(
    private val persistence: ArticleSyncPersistence,
    private val pendingStatusUploader: PendingArticleStatusUploader,
    private val offlineBacklogTopUp: OfflineBacklogTopUp,
    private val retentionCoordinator: ArticleRetentionCoordinator,
    private val api: FeedBackend,
    private val preferences: SyncPreferences,
    private val performance: SyncPerformanceTracker,
    private val backendIdentity: BackendIdentity,
    private val afterPublish: suspend () -> Unit = {}
) : ArticleSyncStore {
    private val syncMutex = Mutex()
    private val syncCoordinator = ArticleSyncCoordinator(
        api = api,
        preferences = preferences,
        onNewRun = persistence::startRun,
        canResume = persistence::canResume
    )

    override suspend fun refreshArticles(forceFullSync: Boolean): ArticleSyncResult = syncMutex.withLock {
        refreshArticlesInternal(forceFullSync)
    }

    override suspend fun uploadReadStatuses(): Exception? = syncMutex.withLock {
        val currentOwner = backendIdentity.cacheOwnerKey()
        checkSession(currentOwner)
        pendingStatusUploader.push(currentOwner, pendingStatusUploader.snapshot())
    }

    private suspend fun refreshArticlesInternal(forceFullSync: Boolean): ArticleSyncResult {
        val currentOwner = backendIdentity.cacheOwnerKey()
        checkSession(currentOwner)
        val pending = pendingStatusUploader.snapshot()

        val (run, published) = try {
            downloadAndPublish(forceFullSync, currentOwner)
        } catch (error: Exception) {
            if (error !is CancellationException && error !is SQLException) {
                pendingStatusUploader.push(currentOwner, pending)
            }
            throw error
        }
        val useIncremental = run.isIncremental
        checkSession(currentOwner)
        val uploadError = pendingStatusUploader.push(currentOwner, pending)
        checkSession(currentOwner)
        val activeFeedIds = published.activeFeedIds
        if (!useIncremental) preferences.setLastFullSyncTimestamp(run.checkpoint.startedAt)
        retentionCoordinator.pruneExpiredReadArticles()
        offlineBacklogTopUp.run(currentOwner)
        checkSession(currentOwner)
        afterPublish()

        performance.logBatchInfo(ENTRIES_PAGE_LIMIT, published.stats.fetched)
        performance.logArticleSyncStats(published.stats)
        preferences.setLastSyncTimestamp(run.checkpoint.startedAt)
        val updatedFeedIds = published.latestByFeed.keys
        val successfulFeedIds = if (useIncremental) updatedFeedIds else activeFeedIds
        return ArticleSyncResult(
            activeFeedIds = activeFeedIds,
            successfulFeedIds = successfulFeedIds,
            updatedFeedIds = updatedFeedIds,
            skippedFeedIds = activeFeedIds - updatedFeedIds,
            newArticles = published.stats.inserted,
            latestPublishedAtByFeed = published.latestByFeed,
            isPartial = uploadError != null,
            statusUploadError = uploadError
        )
    }

    private suspend fun downloadAndPublish(
        forceFullSync: Boolean,
        ownerKey: String
    ): Pair<ArticleSyncRunResult, ArticleSyncPersistence.PublishedSync> = coroutineScope {
        var unreadBefore = emptyMap<Long, Int>()
        var concurrentFeeds: Deferred<Result<List<Feed>>>? = null
        val run = performance.measureSyncTime(SyncPerformanceOperation.ARTICLE_PAGES) {
            syncCoordinator.run(
                forceFullSync = forceFullSync,
                ownerKey = ownerKey,
                onStart = { checkpoint ->
                    if (checkpoint.mode == SyncCheckpointMode.FULL) {
                        unreadBefore = api.getUnreadCounts()
                    } else if (checkpoint.cursor == null) {
                        concurrentFeeds = async { runCatchingCancellable { api.getFeeds() } }
                    }
                }
            ) { entries, runId ->
                checkSession(ownerKey)
                persistence.stagePage(entries, runId)
            }
        }
        checkSession(ownerKey)
        val (feeds, unreadThroughout) = if (run.isIncremental) {
            val earlyFeeds = concurrentFeeds?.await()?.getOrThrow() ?: api.getFeeds()
            val earlyFeedIds = earlyFeeds.mapTo(hashSetOf()) { it.id }
            val resolvedFeeds = if (earlyFeedIds.containsAll(run.fetchedFeedIds)) {
                earlyFeeds
            } else {
                api.getFeeds()
            }
            resolvedFeeds.map { it.toArticleFeedEntity() } to null
        } else {
            val feedsDeferred = async { api.getFeeds().map { it.toArticleFeedEntity() } }
            val unreadAfterDeferred = async { api.getUnreadCounts() }
            val fetchedFeeds = feedsDeferred.await()
            val unreadAfter = unreadAfterDeferred.await()
            fetchedFeeds to unreadAfter.mapValues { (feedId, count) -> minOf(count, unreadBefore[feedId] ?: 0) }
        }
        checkSession(ownerKey)
        val published = try {
            persistence.publish(checkNotNull(run.checkpoint.runId), feeds, unreadThroughout) {
                checkSession(ownerKey)
            }
        } catch (error: IncompleteSyncException) {
            checkSession(ownerKey)
            preferences.setLastFullSyncTimestamp(0L)
            throw error
        }
        run to published
    }

    private fun checkSession(ownerKey: String) {
        if (ownerKey.isNotBlank() && backendIdentity.cacheOwnerKey() != ownerKey) {
            throw StaleSyncSessionException()
        }
    }
}
