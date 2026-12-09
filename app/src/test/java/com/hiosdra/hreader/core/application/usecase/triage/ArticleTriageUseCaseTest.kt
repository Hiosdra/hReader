package com.hiosdra.hreader.core.application.usecase.triage

import com.hiosdra.hreader.core.application.ai.GemmaModelNotInstalledException
import com.hiosdra.hreader.core.application.curation.CurationState
import com.hiosdra.hreader.core.application.curation.InMemoryCurationStore
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import com.hiosdra.hreader.core.application.port.out.InterestProfileStore
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryStore
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import com.hiosdra.hreader.core.application.port.out.TriageArticleSource
import com.hiosdra.hreader.core.application.triage.ArticleTriage
import com.hiosdra.hreader.core.application.triage.NoiseReason
import com.hiosdra.hreader.core.application.triage.TriageCandidate
import com.hiosdra.hreader.core.application.triage.TriageLabel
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

class ArticleTriageUseCaseTest {
    private val now = Instant.parse("2026-12-09T06:00:00Z")
    private val feedUrl = "https://tech.example/feed"
    private val source = mockk<TriageArticleSource>(relaxed = true)
    private val interests = mockk<InterestProfileStore>(relaxed = true)
    private val history = mockk<ReadingHistoryStore>(relaxed = true)
    private val articles = mockk<CurationArticleSource>(relaxed = true)
    private val assistant = mockk<CurationAssistant>()
    private val stories = mockk<StoryStore>(relaxed = true)
    private val embedder = mockk<TextEmbedder> {
        every { modelId } returns "model"
        every { isAvailable() } returns true
    }
    private val curation = InMemoryCurationStore(
        CurationState(rules = listOf(MuteRule("r", feedUrl, "Tech", "Deals", listOf("deal"), Instant.EPOCH)))
    )
    private val useCase = ArticleTriageUseCase(
        source, interests, history, curation, articles, assistant, embedder, stories, Clock.fixed(now, ZoneOffset.UTC)
    )
    private val saved = slot<List<ArticleTriage>>()

    @Test
    fun `hard signals mark noise before the model is asked`() = runBlocking {
        coEvery { source.pendingCandidates(any(), any(), any(), any()) } returns listOf(
            candidate(1, "Best deal today"),
            candidate(2, "Second take on the launch", storyAlreadyRead = true),
            candidate(3, "Newsletter roundup"),
            candidate(4, "Deep dive into kernels")
        )
        coEvery { history.ignoredInList(any(), IGNORED_AFTER_IMPRESSIONS) } returns setOf(url(3))
        coEvery { assistant.findNoise("Tech", any()) } returns Result.success(emptySet())
        coEvery { source.save(capture(saved)) } returns Unit

        val result = useCase.classifyPending()

        assertEquals(TriageRunResult.Classified(count = 4, pendingModel = 0), result)
        val byId = saved.captured.associateBy { it.entryId }
        assertEquals(NoiseReason.MUTE_RULE, byId.getValue(1).noiseReason)
        assertEquals(NoiseReason.STORY_ALREADY_READ, byId.getValue(2).noiseReason)
        assertEquals(NoiseReason.IGNORED_IN_LIST, byId.getValue(3).noiseReason)
        assertEquals(TriageLabel.VALUABLE, byId.getValue(4).label)
        coVerify(exactly = 1) { assistant.findNoise("Tech", listOf("1. Deep dive into kernels — Preview 4")) }
    }

    @Test
    fun `articles close to deep reads are interests and the rest is judged by the model`() = runBlocking {
        coEvery { interests.signals("model") } returns List(20) { floatArrayOf(1f, 0f) }
        coEvery { source.pendingCandidates(any(), any(), any(), any()) } returns listOf(
            candidate(1, "Kotlin coroutines", vector = floatArrayOf(1f, 0f)),
            candidate(2, "Celebrity gossip", vector = floatArrayOf(0f, 1f)),
            candidate(3, "Rust release", vector = floatArrayOf(0f, 1f))
        )
        coEvery { assistant.findNoise("Tech", any()) } returns Result.success(setOf(1))
        coEvery { source.save(capture(saved)) } returns Unit

        useCase.classifyPending()

        val byId = saved.captured.associateBy { it.entryId }
        assertEquals(TriageLabel.INTEREST, byId.getValue(1).label)
        assertEquals(TriageLabel.NOISE, byId.getValue(2).label)
        assertEquals(NoiseReason.MODEL, byId.getValue(2).noiseReason)
        assertEquals(TriageLabel.VALUABLE, byId.getValue(3).label)
    }

    @Test
    fun `without enough signals no interests are proposed and nothing is embedded`() = runBlocking {
        coEvery { interests.signals("model") } returns List(5) { floatArrayOf(1f, 0f) }
        coEvery { source.pendingCandidates(any(), any(), any(), any()) } returns listOf(candidate(1, "Kotlin coroutines"))
        coEvery { assistant.findNoise(any(), any()) } returns Result.success(emptySet())
        coEvery { source.save(capture(saved)) } returns Unit

        useCase.classifyPending()

        assertEquals(TriageLabel.VALUABLE, saved.captured.single().label)
        coVerify(exactly = 0) { embedder.embed(any()) }
    }

    @Test
    fun `a missing model keeps the undecided articles pending`() = runBlocking {
        coEvery { source.pendingCandidates(any(), any(), any(), any()) } returns listOf(
            candidate(1, "Best deal today"),
            candidate(2, "Deep dive into kernels")
        )
        coEvery { assistant.findNoise(any(), any()) } returns Result.failure(GemmaModelNotInstalledException())
        coEvery { source.save(capture(saved)) } returns Unit

        val result = useCase.classifyPending()

        assertEquals(TriageRunResult.Classified(count = 1, pendingModel = 1, modelMissing = true), result)
        assertEquals(listOf(1L), saved.captured.map { it.entryId })
    }

    @Test
    fun `a model error is reported with what was classified`() = runBlocking {
        val error = IllegalStateException("boom")
        coEvery { source.pendingCandidates(any(), any(), any(), any()) } returns listOf(candidate(2, "Deep dive"))
        coEvery { assistant.findNoise(any(), any()) } returns Result.failure(error)

        val result = useCase.classifyPending()

        assertEquals(TriageRunResult.Failed(0, error), result)
    }

    @Test
    fun `nothing pending means nothing to do`() = runBlocking {
        coEvery { source.pendingCandidates(any(), any(), any(), any()) } returns emptyList()

        assertEquals(TriageRunResult.Classified(0, 0), useCase.classifyPending())
        coVerify(exactly = 0) { assistant.findNoise(any(), any()) }
        assertTrue(!saved.isCaptured)
    }

    private fun url(id: Long) = "https://tech.example/$id"

    private fun candidate(
        id: Long,
        title: String,
        storyAlreadyRead: Boolean = false,
        vector: FloatArray? = null
    ) = TriageCandidate(id, feedUrl, "Tech", url(id), title, "Preview $id", storyAlreadyRead, vector)
}
