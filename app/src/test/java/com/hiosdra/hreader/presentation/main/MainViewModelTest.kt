package com.hiosdra.hreader.presentation.main

import io.mockk.coVerify
import androidx.lifecycle.SavedStateHandle
import androidx.paging.PagingData
import com.hiosdra.hreader.core.application.ai.SelectedModelStatus
import com.hiosdra.hreader.core.application.sync.OfflinePreparationProgress
import com.hiosdra.hreader.core.application.sync.SyncOperationId
import com.hiosdra.hreader.core.application.sync.SyncOperationState
import com.hiosdra.hreader.core.application.sync.SyncOperationStatus
import com.hiosdra.hreader.core.application.usecase.main.MainReaderUseCase
import com.hiosdra.hreader.core.domain.model.ArticleStatusCounts
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.text.UiText
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun refreshStopsWhenPrimarySyncCompletesBeforeTheDownstreamPipeline() = runTest {
        val operationId = SyncOperationId("primary")
        val pipeline = MutableStateFlow(SyncOperationStatus(SyncOperationState.RUNNING))
        val primary = MutableStateFlow(
            SyncOperationStatus(
                state = SyncOperationState.RUNNING,
                operationIds = setOf(operationId)
            )
        )
        val reader = mockk<MainReaderUseCase>()
        every { reader.isDemo } returns false
        every { reader.isOnline } returns MutableStateFlow(true)
        every { reader.observeSmartFeaturesEnabled() } returns flowOf(true)
        every { reader.observeSync() } returns pipeline
        every { reader.observeOperation(operationId) } returns primary
        every { reader.observeHasCompletedSync() } returns flowOf(true)
        every { reader.observeOfflinePreparation() } returns flowOf(OfflinePreparationProgress())
        every { reader.observeStatusCounts(any()) } returns flowOf(ArticleStatusCounts(0, 0))
        every { reader.requestRefresh() } returns operationId
        coEvery { reader.ensureCacheOwner() } returns true
        coEvery { reader.getFeed(any()) } returns null
        coEvery { reader.checkSelectedAiModel() } returns SelectedModelStatus.Available

        val viewModel = MainViewModel(
            reader = reader,
            articlePaging = ArticlePagingProvider { flowOf(PagingData.empty()) },
            savedStateHandle = SavedStateHandle(),
            history = mockk(relaxed = true)
        )

        viewModel.refreshFromNetwork()
        runCurrent()
        assertTrue(viewModel.uiState.value.isRefreshing)

        primary.value = SyncOperationStatus(
            state = SyncOperationState.SUCCEEDED,
            operationIds = setOf(operationId)
        )
        runCurrent()

        assertFalse(viewModel.uiState.value.isRefreshing)
    }

    @Test
    fun refreshDuringAnOfflineDownloadExplainsWhyItWaits() = runTest {
        val reader = mockk<MainReaderUseCase>(relaxed = true)
        every { reader.isDemo } returns false
        every { reader.isOnline } returns MutableStateFlow(true)
        every { reader.observeSmartFeaturesEnabled() } returns flowOf(true)
        every { reader.observeSync() } returns flowOf(SyncOperationStatus())
        every { reader.observeHasCompletedSync() } returns flowOf(true)
        every { reader.observeOfflinePreparation() } returns flowOf(OfflinePreparationProgress(isRunning = true))
        every { reader.observeStatusCounts(any()) } returns flowOf(ArticleStatusCounts(0, 0))
        val viewModel = MainViewModel(
            reader = reader,
            articlePaging = ArticlePagingProvider { flowOf(PagingData.empty()) },
            savedStateHandle = SavedStateHandle(),
            history = mockk(relaxed = true)
        )
        runCurrent()

        viewModel.refreshFromNetwork()

        assertEquals(UiText.Resource(R.string.main_refresh_waits_for_offline), viewModel.uiState.value.notice)
        verify(exactly = 0) { reader.requestRefresh() }
        viewModel.dismissNotice()
        assertNull(viewModel.uiState.value.notice)
    }

    @Test
    fun turningSmartFeaturesOffClearsTheModelWarningAndSkipsTheModelCheck() = runTest {
        val smartFeatures = MutableStateFlow(false)
        val reader = mockk<MainReaderUseCase>(relaxed = true)
        every { reader.isDemo } returns false
        every { reader.isOnline } returns MutableStateFlow(true)
        every { reader.observeSmartFeaturesEnabled() } returns smartFeatures
        coEvery { reader.checkSelectedAiModel() } returns SelectedModelStatus.Unavailable("gone")
        val viewModel = MainViewModel(
            reader = reader,
            articlePaging = ArticlePagingProvider { flowOf(PagingData.empty()) },
            savedStateHandle = SavedStateHandle(),
            history = mockk(relaxed = true)
        )
        runCurrent()

        coVerify(exactly = 0) { reader.checkSelectedAiModel() }

        smartFeatures.value = true
        runCurrent()
        assertEquals("gone", viewModel.uiState.value.unavailableAiModelId)

        smartFeatures.value = false
        runCurrent()
        assertNull(viewModel.uiState.value.unavailableAiModelId)
    }
}
