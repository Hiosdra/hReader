package com.hiosdra.hreader.core.application.usecase.story

import com.hiosdra.hreader.core.application.port.out.FakeSmartFeaturesPreferences
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import com.hiosdra.hreader.core.application.story.StoryCandidate
import com.hiosdra.hreader.core.application.story.StoryEmbedding
import com.hiosdra.hreader.core.application.story.StoryLink
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class StoryGroupingUseCaseTest {
    private val now = Instant.parse("2026-12-02T08:00:00Z")
    private val store = mockk<StoryStore>(relaxed = true)
    private val embedder = mockk<TextEmbedder>()
    private val smartFeatures = FakeSmartFeaturesPreferences()
    private val useCase = StoryGroupingUseCase(store, embedder, smartFeatures, Clock.fixed(now, ZoneOffset.UTC))

    @Test
    fun `articles are not embedded while smart features are off`() = runBlocking {
        smartFeatures.setSmartFeaturesEnabled(false)

        assertEquals(StoryGroupingResult.Disabled, useCase.refresh())
        coVerify(exactly = 0) { store.articlesMissingEmbedding(any(), any(), any()) }
    }

    @Test
    fun `turning smart features off during a run stores nothing`() = runBlocking {
        every { embedder.isAvailable() } returns true
        every { embedder.modelId } returns "model"
        coEvery { store.articlesMissingEmbedding(any(), "model", any()) } returns listOf(
            StoryCandidate(1, "verge", "Pixel 11 announced", "Google shows the Pixel 11", now)
        )
        coEvery { embedder.embed(any()) } answers {
            smartFeatures.setSmartFeaturesEnabled(false)
            Result.success(floatArrayOf(2f, 0f))
        }

        assertEquals(StoryGroupingResult.Disabled, useCase.refresh())
        coVerify(exactly = 0) { store.saveEmbeddings(any(), any(), any()) }
        coVerify(exactly = 0) { store.replaceLinks(any(), any()) }
    }

    @Test
    fun `nothing happens when the model is not bundled`() = runBlocking {
        every { embedder.isAvailable() } returns false

        assertEquals(StoryGroupingResult.ModelUnavailable, useCase.refresh())
        coVerify(exactly = 0) { store.articlesMissingEmbedding(any(), any(), any()) }
    }

    @Test
    fun `new articles are embedded, normalized and grouped across the window`() = runBlocking {
        every { embedder.isAvailable() } returns true
        every { embedder.modelId } returns "model"
        coEvery { store.articlesMissingEmbedding(any(), "model", any()) } returns listOf(
            StoryCandidate(1, "verge", "Pixel 11 announced", "Google shows the Pixel 11", now)
        )
        coEvery { embedder.embed(any()) } returns Result.success(floatArrayOf(2f, 0f))
        coEvery { store.embeddingsSince(any(), "model") } returns listOf(
            StoryEmbedding(1, "verge", now, floatArrayOf(1f, 0f)),
            StoryEmbedding(2, "authority", now, floatArrayOf(1f, 0f))
        )
        val saved = slot<Map<Long, FloatArray>>()
        val links = slot<List<StoryLink>>()
        coEvery { store.saveEmbeddings(capture(saved), "model", now) } returns Unit
        coEvery { store.replaceLinks(listOf(1L, 2L), capture(links)) } returns Unit

        val result = useCase.refresh()

        assertEquals(StoryGroupingResult.Grouped(embedded = 1, linkedArticles = 2), result)
        assertEquals(1f, saved.captured.getValue(1L)[0], 0.0001f)
        assertTrue(links.captured.all { it.storyId == 1L })
        coVerify { embedder.embed("Pixel 11 announced. Google shows the Pixel 11") }
    }

    @Test
    fun `a failing embedding keeps the finished work and stops`() = runBlocking {
        every { embedder.isAvailable() } returns true
        every { embedder.modelId } returns "model"
        coEvery { store.articlesMissingEmbedding(any(), any(), any()) } returns listOf(
            StoryCandidate(1, "a", "One", null, now),
            StoryCandidate(2, "b", "Two", null, now)
        )
        coEvery { embedder.embed("One") } returns Result.success(floatArrayOf(1f))
        coEvery { embedder.embed("Two") } returns Result.failure(IllegalStateException("boom"))

        val result = useCase.refresh()

        assertTrue(result is StoryGroupingResult.Failed)
        coVerify { store.saveEmbeddings(match { it.keys == setOf(1L) }, "model", now) }
        coVerify(exactly = 0) { store.replaceLinks(any(), any()) }
    }
}
