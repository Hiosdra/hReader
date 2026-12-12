package com.hiosdra.hreader.adapter.persistence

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
    private val backendIdentity: BackendIdentity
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

    private suspend fun refreshArticlesInternal(forceFullSync: Boolean): ArticleSyncResult {
        val currentOwner = backendIdentity.cacheOwnerKey()
        checkSession(currentOwner)
        val pending = pendingStatusUploader.snapshot()

        val run = performance.measureSyncTime(SyncPerformanceOperation.ARTICLE_PAGES) {
            syncCoordinator.run(forceFullSync, currentOwner) { entries, runId ->
                checkSession(currentOwner)
                persistence.stagePage(entries, runId)
            }
        }
        val useIncremental = run.isIncremental

        checkSession(currentOwner)
        val feeds = api.getFeeds().map { it.toArticleFeedEntity() }
        checkSession(currentOwner)
        val unreadCounts = if (useIncremental) null else api.getUnreadCounts()
        val published = try {
            persistence.publish(checkNotNull(run.checkpoint.runId), feeds, unreadCounts) {
                checkSession(currentOwner)
            }
        } catch (error: IncompleteSyncException) {
            checkSession(currentOwner)
            preferences.setLastFullSyncTimestamp(0L)
            throw error
        }
        checkSession(currentOwner)
        pendingStatusUploader.push(currentOwner, pending)
        checkSession(currentOwner)
        val activeFeedIds = published.activeFeedIds
        if (!useIncremental) preferences.setLastFullSyncTimestamp(run.checkpoint.startedAt)
        retentionCoordinator.pruneExpiredReadArticles()
        offlineBacklogTopUp.run(currentOwner)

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
            latestPublishedAtByFeed = published.latestByFeed
        )
    }

    private fun checkSession(ownerKey: String) {
        if (ownerKey.isNotBlank() && backendIdentity.cacheOwnerKey() != ownerKey) {
            throw StaleSyncSessionException()
        }
    }
}
