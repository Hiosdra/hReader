package com.hiosdra.hreader.presentation.briefing

import com.hiosdra.hreader.core.application.briefing.BriefArticle
import com.hiosdra.hreader.core.application.briefing.ItemKey
import com.hiosdra.hreader.core.application.usecase.briefing.BriefingUseCase
import com.hiosdra.hreader.core.application.usecase.briefing.Edition
import com.hiosdra.hreader.core.application.usecase.briefing.Playback
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class BriefingViewModelTest {
    private val deal = BriefArticle(1, ItemKey("feed", "url"), "Shop", "A deal", Instant.EPOCH)
    private val briefing = mockk<BriefingUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { briefing.playback } returns flowOf(Playback())
        coEvery { briefing.edition(any()) } returns Edition(emptyList(), emptyList(), true, false, listOf(deal))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun refreshIsIgnoredWhileMarking() {
        val marked = CompletableDeferred<Set<Long>>()
        coEvery { briefing.markRead(listOf(deal)) } coAnswers { marked.await() }
        val viewModel = BriefingViewModel(-1L, briefing)
        viewModel.markRead(ReadGroup.PROMOTIONS)
        viewModel.reload()
        marked.complete(setOf(1L))
        assertEquals(mapOf(ReadGroup.PROMOTIONS to setOf(1L)), viewModel.state.value.markedRead)
        coVerify(exactly = 1) { briefing.edition(any()) }
        viewModel.reload()
        assertEquals(emptyMap<ReadGroup, Set<Long>>(), viewModel.state.value.markedRead)
    }
}
