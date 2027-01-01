package com.hiosdra.hreader.core.application.usecase.main

import com.hiosdra.hreader.core.application.port.out.FakeSmartFeaturesPreferences
import com.hiosdra.hreader.core.application.port.out.AiModelCatalog
import com.hiosdra.hreader.core.application.port.out.ArticleMutationStore
import com.hiosdra.hreader.core.application.port.out.ArticleQueryStore
import com.hiosdra.hreader.core.application.port.out.CacheStore
import com.hiosdra.hreader.core.application.port.out.NetworkStatus
import com.hiosdra.hreader.core.application.port.out.SyncHealthStore
import com.hiosdra.hreader.core.application.port.out.SyncRequester
import com.hiosdra.hreader.core.application.sync.SyncHealthSnapshot
import com.hiosdra.hreader.core.application.sync.SyncOperationId
import com.hiosdra.hreader.core.application.sync.SyncOperationState
import com.hiosdra.hreader.core.application.sync.SyncOperationStatus
import com.hiosdra.hreader.core.application.sync.SyncIntent
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainReaderUseCaseTest {
    @Test
    fun restoredDemoRebuildsOnlyAnEmptyIdleInbox() = runTest {
        val articles = mockk<ArticleQueryStore>()
        val counts = MutableStateFlow(com.hiosdra.hreader.core.domain.model.ArticleStatusCounts(0, 0))
        every { articles.observeStatusCounts(null) } returns counts
        val sync = mockk<SyncRequester>(relaxed = true)
        val active = MutableStateFlow(true)
        every { sync.observeSyncActivity() } returns active
        val network = mockk<NetworkStatus>()
        every { network.isOnline } returns MutableStateFlow(false)
        val reader = MainReaderUseCase(
            articles, mockk(), mockk(relaxed = true), mockk(), mockk(), sync, mockk(),
            FakeSmartFeaturesPreferences(), network
        ) { true }
        reader.ensureCacheOwner()
        active.value = false
        counts.value = counts.value.copy(read = 90)
        reader.ensureCacheOwner()
        io.mockk.verify(exactly = 0) { sync.request(any()) }
        counts.value = counts.value.copy(read = 0)
        reader.ensureCacheOwner()
        io.mockk.verify(exactly = 1) { sync.request(SyncIntent.User(forceFullSync = true, userVisible = false)) }
    }

    @Test
    fun `manual refresh asks for all unread pages only when the server hides read changes`() {
        val network = mockk<NetworkStatus>()
        every { network.isOnline } returns MutableStateFlow(true)
        val sync = mockk<SyncRequester>()
        val operation = SyncOperationId("manual")
        every { sync.request(any()) } returns operation
        val backend = mockk<FeedBackend>()
        val reader = MainReaderUseCase(mockk(), mockk(), mockk(), mockk(), mockk(), sync, backend, FakeSmartFeaturesPreferences(), network)

        every { backend.reportsReadChanges } returns true
        assertEquals(operation, reader.requestRefresh())
        every { backend.reportsReadChanges } returns false
        assertEquals(operation, reader.requestRefresh())

        verifyOrder {
            sync.request(SyncIntent.User(forceFullSync = false, userVisible = true))
            sync.request(SyncIntent.User(forceFullSync = true, userVisible = true))
        }
    }

    @Test
    fun `completed sync follows the persisted successful timestamp`() = runTest {
        val snapshots = MutableStateFlow(SyncHealthSnapshot())
        val syncHealth = mockk<SyncHealthStore>()
        val network = mockk<NetworkStatus>()
        every { syncHealth.observe() } returns snapshots
        every { network.isOnline } returns MutableStateFlow(true)

        val reader = MainReaderUseCase(
            articles = mockk<ArticleQueryStore>(relaxed = true),
            articleMutations = mockk<ArticleMutationStore>(relaxed = true),
            cache = mockk<CacheStore>(relaxed = true),
            aiModels = mockk<AiModelCatalog>(relaxed = true),
            syncHealth = syncHealth,
            sync = mockk<SyncRequester>(relaxed = true),
            backend = mockk<FeedBackend>(relaxed = true),
            smartFeatures = FakeSmartFeaturesPreferences(),
            network = network
        )
        val values = mutableListOf<Boolean>()
        val collection = launch {
            reader.observeHasCompletedSync().take(2).toList(values)
        }

        runCurrent()
        snapshots.value = SyncHealthSnapshot(lastSuccessfulSyncAt = 1L)
        collection.join()

        assertEquals(listOf(false, true), values)
    }

    @Test
    fun `operation observation is scoped to the requested work`() = runTest {
        val operationId = SyncOperationId("primary")
        val sync = mockk<SyncRequester>()
        every { sync.observeOperation(operationId) } returns flowOf(
            SyncOperationStatus(
                state = SyncOperationState.SUCCEEDED,
                operationIds = setOf(operationId)
            )
        )

        val reader = MainReaderUseCase(
            articles = mockk<ArticleQueryStore>(relaxed = true),
            articleMutations = mockk<ArticleMutationStore>(relaxed = true),
            cache = mockk<CacheStore>(relaxed = true),
            aiModels = mockk<AiModelCatalog>(relaxed = true),
            syncHealth = mockk<SyncHealthStore>(relaxed = true),
            sync = sync,
            backend = mockk<FeedBackend>(relaxed = true),
            smartFeatures = FakeSmartFeaturesPreferences(),
            network = mockk<NetworkStatus> {
                every { isOnline } returns MutableStateFlow(true)
            }
        )

        assertEquals(
            SyncOperationState.SUCCEEDED,
            reader.observeOperation(operationId).first().state
        )
    }
}
