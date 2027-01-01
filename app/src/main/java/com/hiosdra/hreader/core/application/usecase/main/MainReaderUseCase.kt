package com.hiosdra.hreader.core.application.usecase.main

import com.hiosdra.hreader.core.application.port.out.SmartFeaturesPreferences
import com.hiosdra.hreader.core.application.ai.SelectedModelStatus
import com.hiosdra.hreader.core.application.port.out.AiModelCatalog
import com.hiosdra.hreader.core.application.port.out.ArticleMutationStore
import com.hiosdra.hreader.core.application.port.out.BulkReadMarker
import com.hiosdra.hreader.core.application.port.out.ArticleQueryStore
import com.hiosdra.hreader.core.application.port.out.CacheStore
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.core.application.port.out.NetworkStatus
import com.hiosdra.hreader.core.application.port.out.SyncHealthStore
import com.hiosdra.hreader.core.application.port.out.SyncRequester
import com.hiosdra.hreader.core.application.sync.SyncIntent
import com.hiosdra.hreader.core.application.sync.OfflinePreparationProgress
import com.hiosdra.hreader.core.application.sync.SyncOperationStatus
import com.hiosdra.hreader.core.application.sync.SyncOperationId
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import com.hiosdra.hreader.core.domain.model.ArticleStatusCounts
import com.hiosdra.hreader.core.domain.model.Feed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant

class MainReaderUseCase(
    private val articles: ArticleQueryStore,
    private val articleMutations: ArticleMutationStore,
    private val cache: CacheStore,
    private val aiModels: AiModelCatalog,
    private val syncHealth: SyncHealthStore,
    private val sync: SyncRequester,
    private val backend: FeedBackend,
    private val smartFeatures: SmartFeaturesPreferences,
    network: NetworkStatus,
    private val demoActive: () -> Boolean = { false }
) {
    val isDemo: Boolean get() = demoActive()
    val isOnline: StateFlow<Boolean> = network.isOnline

    fun observeStatusCounts(feedId: Long?): Flow<ArticleStatusCounts> = articles.observeStatusCounts(feedId)

    suspend fun getFeed(feedId: Long): Feed? = articles.getFeed(feedId)

    suspend fun ensureCacheOwner(): Boolean {
        val changed = cache.ensureCacheOwner()
        if (isDemo && !sync.observeSyncActivity().first()) {
            val counts = articles.observeStatusCounts(null).first()
            if (counts.read == 0 && counts.unread == 0) {
                sync.request(SyncIntent.User(forceFullSync = true, userVisible = false))
            }
        }
        return changed
    }

    fun requestRefresh(): SyncOperationId? =
        sync.request(SyncIntent.User(forceFullSync = !backend.reportsReadChanges, userVisible = true))

    fun observeSync(): Flow<SyncOperationStatus> = sync.observeRequestedSync()

    fun observeOperation(operationId: SyncOperationId): Flow<SyncOperationStatus> =
        sync.observeOperation(operationId)

    fun observeHasCompletedSync(): Flow<Boolean> = syncHealth.observe()
        .map { it.lastSuccessfulSyncAt > 0L }
        .distinctUntilChanged()

    fun prepareForOffline(): SyncOperationId? = sync.prepareForOffline()

    fun observeOfflinePreparation(): Flow<OfflinePreparationProgress> = sync.observeOfflinePreparation()

    suspend fun markUnreadAsRead(feedId: Long?): BulkReadMarker = articleMutations.markUnreadAsRead(feedId)

    suspend fun undoBulkRead(marker: BulkReadMarker): Int = articleMutations.undoBulkRead(marker)

    suspend fun updateReadStatus(articleIds: List<Long>, read: Boolean) = articleMutations.updateReadStatus(
        articleIds.map(Long::toString),
        if (read) ArticleStatus.READ else ArticleStatus.UNREAD
    )

    fun observeSmartFeaturesEnabled(): Flow<Boolean> = smartFeatures.observeSmartFeaturesEnabled()

    suspend fun checkSelectedAiModel(): SelectedModelStatus = aiModels.checkSelectedModel()

    suspend fun refreshAiModelCatalogIfStale(): Boolean = aiModels.refreshCatalogIfStale()
}
