package com.hiosdra.hreader.core.application.usecase.history

import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryPreferences
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingHistoryUseCaseTest {
    private val now = Instant.parse("2026-12-02T08:00:00Z")
    private val store = mockk<ReadingHistoryStore>(relaxed = true)
    private var enabled = true
    private val preferences = mockk<ReadingHistoryPreferences>(relaxed = true).also {
        every { it.isReadingHistoryEnabled() } answers { enabled }
    }

    @Test
    fun `records interactions with the current time when enabled`() = runTest(UnconfinedTestDispatcher()) {
        val useCase = useCase(backgroundScope)

        useCase.recordInteraction(5L, ArticleInteraction.SHARED)

        coVerify(exactly = 1) { store.recordInteraction(5L, ArticleInteraction.SHARED, now) }
    }

    @Test
    fun `records nothing while reading history is turned off`() = runTest(UnconfinedTestDispatcher()) {
        enabled = false
        val useCase = useCase(backgroundScope)

        useCase.recordInteraction(5L, ArticleInteraction.SHARED)
        useCase.recordImpressions(listOf(1L, 2L))
        useCase.recordBulkRead(now, ArticleInteraction.MARKED_READ_IN_BULK)

        coVerify(exactly = 0) { store.recordInteraction(any(), any(), any()) }
        coVerify(exactly = 0) { store.recordImpressions(any(), any()) }
        coVerify(exactly = 0) { store.recordBulkRead(any(), any()) }
    }

    @Test
    fun `interest capture runs after a clear queued before it and not while history is off`() =
        runTest(UnconfinedTestDispatcher()) {
            val useCase = useCase(backgroundScope)
            val calls = mutableListOf<String>()
            coEvery { store.clear() } answers { calls += "clear" }

            useCase.clear()
            assertEquals(3, useCase.captureInterestSignals { calls += "capture"; 3 })
            enabled = false
            assertEquals(0, useCase.captureInterestSignals { calls += "late"; 9 })

            assertEquals(listOf("clear", "capture"), calls)
        }

    @Test
    fun `undoing a bulk read is applied after the bulk read was recorded`() = runTest(UnconfinedTestDispatcher()) {
        val useCase = useCase(backgroundScope)

        useCase.recordBulkRead(now, ArticleInteraction.MARKED_READ_IN_BULK)
        useCase.forgetBulkRead(now)

        coVerifyOrder {
            store.recordBulkRead(now, ArticleInteraction.MARKED_READ_IN_BULK)
            store.forgetBulkRead(now)
        }
    }

    @Test
    fun `a failing write does not stop later writes`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { store.recordInteraction(1L, any(), any()) } throws IllegalStateException("disk full")
        val useCase = useCase(backgroundScope)

        useCase.recordInteraction(1L, ArticleInteraction.SHARED)
        useCase.recordInteraction(2L, ArticleInteraction.SHARED)

        coVerify(exactly = 1) { store.recordInteraction(2L, ArticleInteraction.SHARED, now) }
    }

    @Test
    fun `export waits for pending writes and returns the store output`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { store.exportJson(now) } returns "{}"
        val useCase = useCase(backgroundScope)

        useCase.recordImpressions(listOf(3L))

        assertEquals("{}", useCase.exportJson())
        coVerifyOrder {
            store.recordImpressions(setOf(3L), now)
            store.exportJson(now)
        }
    }

    private fun useCase(scope: kotlinx.coroutines.CoroutineScope) = ReadingHistoryUseCase(
        store = store,
        preferences = preferences,
        scope = scope,
        clock = Clock.fixed(now, ZoneOffset.UTC)
    )
}
