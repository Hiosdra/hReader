package com.hiosdra.hreader.core.application.usecase.triage

import com.hiosdra.hreader.core.application.ai.GemmaModelNotInstalledException
import com.hiosdra.hreader.core.application.curation.CurationState
import com.hiosdra.hreader.core.application.curation.InMemoryCurationStore
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import com.hiosdra.hreader.core.application.port.out.InterestProfileStore
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryStore
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import com.hiosdra.hreader.core.application.port.out.TriageArticleSource
import com.hiosdra.hreader.core.application.story.StoryCandidate
import com.hiosdra.hreader.core.application.triage.ArticleTriage
import com.hiosdra.hreader.core.application.triage.InterestProgress
import com.hiosdra.hreader.core.application.triage.NoiseReason
import com.hiosdra.hreader.core.application.triage.TriageCandidate
import com.hiosdra.hreader.core.application.triage.TriageItem
import com.hiosdra.hreader.core.application.triage.TriageLabel
import com.hiosdra.hreader.core.application.usecase.history.ReadingHistoryUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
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
    private val saved = mutableListOf<List<ArticleTriage>>()
    private val source = mockk<TriageArticleSource>(relaxed = true) {
        coEvery { save(any()) } answers { saved += firstArg<List<ArticleTriage>>() }
        coEvery { saveClassified(any()) } answers { saved += firstArg<List<ArticleTriage>>() }
    }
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
    private val historyWrites = mockk<ReadingHistoryUseCase> {
        coEvery { captureInterestSignals(any()) } coAnswers { firstArg<suspend () -> Int>().invoke() }
    }
    private val useCase = ArticleTriageUseCase(
        source, interests, history, curation, articles, assistant, embedder, stories, historyWrites,
        Clock.fixed(now, ZoneOffset.UTC)
    )
    private val savedById: Map<Long, ArticleTriage>
        get() = saved.flatten().associateBy { it.entryId }

    @Test
    fun `hard signals mark noise before the model is asked`() = runBlocking {
        pending(
            candidate(1, "Best deal today"),
            candidate(2, "Second take on the launch", storyAlreadyRead = true),
            candidate(3, "Newsletter roundup"),
            candidate(4, "Deep dive into kernels")
        )
        coEvery { history.ignoredInList(any(), IGNORED_AFTER_IMPRESSIONS, IGNORED_MIN_SPAN) } returns setOf(url(3))
        coEvery { assistant.findNoise("Tech", any(), any()) } returns Result.success(emptySet())

        val result = useCase.classifyPending()

        assertEquals(TriageRunResult.Classified(count = 4, pendingModel = 0), result)
        assertEquals(NoiseReason.MUTE_RULE, savedById.getValue(1).noiseReason)
        assertEquals(NoiseReason.STORY_ALREADY_READ, savedById.getValue(2).noiseReason)
        assertEquals(NoiseReason.IGNORED_IN_LIST, savedById.getValue(3).noiseReason)
        assertEquals(TriageLabel.VALUABLE, savedById.getValue(4).label)
        coVerify(exactly = 1) { assistant.findNoise("Tech", listOf("1. Deep dive into kernels — Preview 4"), emptyList()) }
    }

    @Test
    fun `hard decisions are saved before the model is asked`() = runBlocking {
        pending(candidate(1, "Best deal today"), candidate(2, "Deep dive"))
        coEvery { assistant.findNoise(any(), any(), any()) } answers {
            assertEquals(listOf(1L), saved.flatten().map { it.entryId })
            Result.success(emptySet())
        }

        useCase.classifyPending()

        assertEquals(listOf(listOf(1L), listOf(2L)), saved.map { batch -> batch.map { it.entryId } })
    }

    @Test
    fun `articles close to deep reads are interests and the rest is judged by the model`() = runBlocking {
        signals(List(20) { index -> if (index % 2 == 0) floatArrayOf(1f, 0f) else floatArrayOf(0.8f, 0.6f) })
        pending(
            candidate(1, "Kotlin coroutines", vector = floatArrayOf(1f, 0f)),
            candidate(2, "Celebrity gossip", vector = floatArrayOf(0f, 1f)),
            candidate(3, "Rust release", vector = floatArrayOf(0f, 1f))
        )
        coEvery { assistant.findNoise("Tech", any(), any()) } returns Result.success(setOf(1))

        useCase.classifyPending()

        assertEquals(TriageLabel.INTEREST, savedById.getValue(1).label)
        assertEquals(TriageLabel.NOISE, savedById.getValue(2).label)
        assertEquals(NoiseReason.MODEL, savedById.getValue(2).noiseReason)
        assertEquals(TriageLabel.VALUABLE, savedById.getValue(3).label)
    }

    @Test
    fun `valuable articles are promoted once the profile matches them and never sent to the model again`() = runBlocking {
        signals(List(20) { floatArrayOf(1f, 0f) })
        pending(
            candidate(1, "Kotlin coroutines", vector = floatArrayOf(1f, 0f), currentLabel = TriageLabel.VALUABLE),
            candidate(2, "Rust release", vector = floatArrayOf(0f, 1f), currentLabel = TriageLabel.VALUABLE)
        )

        val result = useCase.classifyPending()

        assertEquals(TriageRunResult.Classified(count = 1, pendingModel = 0), result)
        assertEquals(TriageLabel.INTEREST, savedById.getValue(1).label)
        assertEquals(TriageLabel.VALUABLE, savedById.getValue(2).label)
        coVerify(exactly = 0) { assistant.findNoise(any(), any(), any()) }
    }

    @Test
    fun `classified articles turn into noise when a hard signal arrives later, unless the reader kept them`() =
        runBlocking {
            pending(
                candidate(1, "Launch recap", storyAlreadyRead = true, currentLabel = TriageLabel.VALUABLE),
                candidate(2, "Launch analysis", storyAlreadyRead = true, currentLabel = TriageLabel.VALUABLE, kept = true),
                candidate(3, "Kernel notes", currentLabel = TriageLabel.INTEREST),
                candidate(4, "Best deal today", currentLabel = TriageLabel.VALUABLE, kept = true)
            )
            coEvery { history.ignoredInList(any(), any(), any()) } returns setOf(url(3))

            useCase.classifyPending()

            assertEquals(NoiseReason.STORY_ALREADY_READ, savedById.getValue(1).noiseReason)
            assertEquals(NoiseReason.IGNORED_IN_LIST, savedById.getValue(3).noiseReason)
            assertEquals(ArticleTriage(2, TriageLabel.VALUABLE, null, null, now, kept = true), savedById.getValue(2))
            assertEquals(ArticleTriage(4, TriageLabel.VALUABLE, null, null, now, kept = true), savedById.getValue(4))
            coVerify { history.ignoredInList(listOf(url(1), url(3)), any(), any()) }
            coVerify(exactly = 0) { assistant.findNoise(any(), any(), any()) }
        }

    @Test
    fun `unchanged classified articles are stamped again so the next run reaches older ones`() = runBlocking {
        pending(candidate(1, "Kernel notes", currentLabel = TriageLabel.INTEREST, currentScore = 0.8f))

        val result = useCase.classifyPending()

        assertEquals(TriageRunResult.Classified(count = 0, pendingModel = 0), result)
        assertEquals(listOf(ArticleTriage(1, TriageLabel.INTEREST, null, 0.8f, now)), saved.flatten())
    }

    @Test
    fun `a kept article keeps its mark when it is promoted to an interest`() = runBlocking {
        signals(List(20) { floatArrayOf(1f, 0f) })
        pending(candidate(1, "Kotlin", vector = floatArrayOf(1f, 0f), currentLabel = TriageLabel.VALUABLE, kept = true))

        useCase.classifyPending()

        assertEquals(ArticleTriage(1, TriageLabel.INTEREST, null, 1f, now, kept = true), savedById.getValue(1))
    }

    @Test
    fun `deep reads are captured through the serialized history writes`() = runBlocking {
        pending()

        useCase.classifyPending()

        coVerify { historyWrites.captureInterestSignals(any()) }
        coVerify { interests.captureDeepReads(any(), "model") }
    }

    @Test
    fun `without enough signals nothing is embedded`() = runBlocking {
        signals(List(5) { floatArrayOf(1f, 0f) })
        pending(candidate(1, "Kotlin coroutines"))
        coEvery { assistant.findNoise(any(), any(), any()) } returns Result.success(emptySet())

        useCase.classifyPending()

        assertEquals(TriageLabel.VALUABLE, savedById.getValue(1).label)
        coVerify(exactly = 0) { embedder.embed(any()) }
    }

    @Test
    fun `deep reads without an embedding are embedded before the profile is captured`() = runBlocking {
        coEvery { interests.deepReadsMissingEmbedding(any(), "model", MAX_DEEP_READ_BACKFILL) } returns listOf(
            StoryCandidate(7, feedUrl, "Long read", "Body", now)
        )
        coEvery { embedder.embed(any()) } returns Result.success(floatArrayOf(3f, 4f))
        pending()

        useCase.classifyPending()

        coVerify(ordering = io.mockk.Ordering.ORDERED) {
            stories.saveEmbeddings(match { it.keys == setOf(7L) && it.getValue(7L).toList() == listOf(0.6f, 0.8f) }, "model", now)
            interests.captureDeepReads(any(), "model")
        }
    }

    @Test
    fun `titles the reader kept steer the model for that feed`() = runBlocking {
        pending(candidate(4, "Deep dive into kernels"))
        coEvery {
            history.recentInteractionTitles(feedUrl, ArticleInteraction.KEPT_FROM_NOISE, KEPT_EXAMPLES_PER_PROMPT)
        } returns listOf("Kernel release notes")
        coEvery { assistant.findNoise(any(), any(), any()) } returns Result.success(emptySet())

        useCase.classifyPending()

        coVerify { assistant.findNoise("Tech", any(), listOf("Kernel release notes")) }
    }

    @Test
    fun `kept flags steer the model even without reading history`() = runBlocking {
        pending(candidate(4, "Deep dive into kernels"))
        coEvery { source.keptTitles(feedUrl, KEPT_EXAMPLES_PER_PROMPT) } returns listOf("Compiler internals", "Kernel release notes")
        coEvery {
            history.recentInteractionTitles(feedUrl, ArticleInteraction.KEPT_FROM_NOISE, KEPT_EXAMPLES_PER_PROMPT)
        } returns listOf("Kernel release notes")
        coEvery { assistant.findNoise(any(), any(), any()) } returns Result.success(emptySet())

        useCase.classifyPending()

        coVerify { assistant.findNoise("Tech", any(), listOf("Compiler internals", "Kernel release notes")) }
    }

    @Test
    fun `a missing model keeps the undecided articles pending`() = runBlocking {
        pending(candidate(1, "Best deal today"), candidate(2, "Deep dive into kernels"))
        coEvery { assistant.findNoise(any(), any(), any()) } returns Result.failure(GemmaModelNotInstalledException())

        val result = useCase.classifyPending()

        assertEquals(TriageRunResult.Classified(count = 1, pendingModel = 1, modelMissing = true), result)
        assertEquals(setOf(1L), savedById.keys)
    }

    @Test
    fun `a model error is reported with what was classified`() = runBlocking {
        val error = IllegalStateException("boom")
        pending(candidate(2, "Deep dive"))
        coEvery { assistant.findNoise(any(), any(), any()) } returns Result.failure(error)

        assertEquals(TriageRunResult.Failed(0, error), useCase.classifyPending())
    }

    @Test
    fun `nothing pending means nothing to do`() = runBlocking {
        pending()

        assertEquals(TriageRunResult.Classified(0, 0), useCase.classifyPending())
        coVerify(exactly = 0) { assistant.findNoise(any(), any(), any()) }
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `keeping moves noise to valuable and restoring puts it back`() = runBlocking {
        val item = TriageItem(5, "Kernel notes", now, TriageLabel.NOISE, NoiseReason.MODEL, 0.4f)

        useCase.keep(item)
        useCase.restore(item)

        assertEquals(
            listOf(
                ArticleTriage(5, TriageLabel.VALUABLE, null, 0.4f, now, kept = true),
                ArticleTriage(5, TriageLabel.NOISE, NoiseReason.MODEL, 0.4f, now, kept = false)
            ),
            saved.flatten()
        )
    }

    @Test
    fun `progress counts signals only when embeddings are available`() = runBlocking {
        coEvery { interests.signalCount("model") } returns 7

        assertEquals(InterestProgress(true, 7, 20), useCase.interestProgress())

        every { embedder.isAvailable() } returns false
        assertEquals(InterestProgress(false, 0, 20), useCase.interestProgress())
    }

    @Test
    fun `stats count triage interactions of the last thirty days`() = runBlocking {
        coEvery { history.interactionCounts(any(), now.minus(TRIAGE_STATS_WINDOW)) } returns mapOf(
            ArticleInteraction.MARKED_READ_AS_NOISE to 40,
            ArticleInteraction.NOISE_READ_UNDONE to 2,
            ArticleInteraction.OPENED_FROM_TRIAGE_INTEREST to 6
        )

        val stats = useCase.stats()

        assertEquals(40, stats.noiseMarkedRead)
        assertEquals(2, stats.noiseReadUndone)
        assertEquals(6, stats.openedInterest)
        assertEquals(0, stats.keptFromNoise)
    }

    private fun pending(vararg candidates: TriageCandidate) {
        coEvery { source.pendingCandidates(any(), any(), any(), any()) } returns candidates.toList()
    }

    private fun signals(vectors: List<FloatArray>) {
        coEvery { interests.signals("model") } returns vectors
    }

    private fun url(id: Long) = "https://tech.example/$id"

    private fun candidate(
        id: Long,
        title: String,
        storyAlreadyRead: Boolean = false,
        vector: FloatArray? = null,
        currentLabel: TriageLabel? = null,
        kept: Boolean = false,
        currentScore: Float? = null
    ) = TriageCandidate(
        id, feedUrl, "Tech", url(id), title, "Preview $id", storyAlreadyRead, vector, currentLabel, kept, currentScore
    )
}
