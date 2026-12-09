package com.hiosdra.hreader.core.application.usecase.triage

import com.hiosdra.hreader.core.application.ai.GemmaModelNotInstalledException
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.curation.titleMatchesMuteKeywords
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import com.hiosdra.hreader.core.application.port.out.CurationStore
import com.hiosdra.hreader.core.application.port.out.InterestProfileStore
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryStore
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import com.hiosdra.hreader.core.application.port.out.TriageArticleSource
import com.hiosdra.hreader.core.application.story.storyText
import com.hiosdra.hreader.core.application.story.truncateAndNormalize
import com.hiosdra.hreader.core.application.triage.ArticleTriage
import com.hiosdra.hreader.core.application.triage.INTEREST_THRESHOLD
import com.hiosdra.hreader.core.application.triage.MIN_INTEREST_SIGNALS
import com.hiosdra.hreader.core.application.triage.NoiseReason
import com.hiosdra.hreader.core.application.triage.TriageCandidate
import com.hiosdra.hreader.core.application.triage.TriageFeed
import com.hiosdra.hreader.core.application.triage.TriageItem
import com.hiosdra.hreader.core.application.triage.TriageLabel
import com.hiosdra.hreader.core.application.triage.interestScore
import com.hiosdra.hreader.core.application.usecase.curation.CurationRunResult
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.Duration
import java.time.Instant

val TRIAGE_LOOKBACK: Duration = Duration.ofDays(14)
val INTEREST_LOOKBACK: Duration = Duration.ofDays(180)
const val IGNORED_AFTER_IMPRESSIONS = 4
const val ARTICLES_PER_PROMPT = 30
const val MAX_PROMPTS_PER_RUN = 8
private const val MAX_CANDIDATES = 600
private const val MAX_PREVIEW_CHARACTERS = 140

sealed interface TriageRunResult {
    data class Classified(val count: Int, val pendingModel: Int, val modelMissing: Boolean = false) : TriageRunResult
    data class Failed(val classified: Int, val error: Throwable) : TriageRunResult
}

class ArticleTriageUseCase(
    private val source: TriageArticleSource,
    private val interests: InterestProfileStore,
    private val history: ReadingHistoryStore,
    private val curation: CurationStore,
    private val articles: CurationArticleSource,
    private val assistant: CurationAssistant,
    private val embedder: TextEmbedder,
    private val stories: StoryStore,
    private val clock: Clock = Clock.systemUTC()
) {
    fun observeFeed(feedId: Long): Flow<List<TriageItem>> = source.observeFeed(feedId)

    suspend fun feed(feedId: Long): TriageFeed? = source.feed(feedId)

    suspend fun markRead(entryIds: Collection<Long>): Set<Long> = articles.markRead(entryIds)

    suspend fun markUnread(entryIds: Collection<Long>) = articles.markUnread(entryIds)

    suspend fun classifyPending(feedUrl: String? = null, maxPrompts: Int = MAX_PROMPTS_PER_RUN): TriageRunResult {
        val now = clock.instant()
        source.deleteOrphans()
        val embeddingsReady = embedder.isAvailable()
        val signals = if (embeddingsReady) interestSignals(now) else emptyList()
        val candidates = source.pendingCandidates(now.minus(TRIAGE_LOOKBACK), embedder.modelId, MAX_CANDIDATES, feedUrl)
        if (candidates.isEmpty()) return TriageRunResult.Classified(0, 0)
        val vectors = if (signals.size >= MIN_INTEREST_SIGNALS) vectorsFor(candidates, now) else emptyMap()
        val ignored = history.ignoredInList(candidates.map { it.url }, IGNORED_AFTER_IMPRESSIONS)
        val rules = curation.current().rules.groupBy { it.feedUrl }
        val decided = mutableListOf<ArticleTriage>()
        val toJudge = mutableListOf<Pair<TriageCandidate, Float?>>()
        candidates.forEach { candidate ->
            val noise = candidate.hardNoise(rules[candidate.feedUrl].orEmpty(), ignored)
            val score = vectors[candidate.entryId]?.let { interestScore(it, signals) }
            when {
                noise != null -> decided += candidate.triage(TriageLabel.NOISE, noise, score, now)
                score != null && score >= INTEREST_THRESHOLD ->
                    decided += candidate.triage(TriageLabel.INTEREST, null, score, now)
                else -> toJudge += candidate to score
            }
        }
        val judged = judge(toJudge, maxPrompts, now)
        source.save(decided + judged.results)
        val classified = decided.size + judged.results.size
        val error = judged.error
        if (error != null && error !is GemmaModelNotInstalledException) return TriageRunResult.Failed(classified, error)
        return TriageRunResult.Classified(
            count = classified,
            pendingModel = toJudge.size - judged.results.size,
            modelMissing = error is GemmaModelNotInstalledException
        )
    }

    private suspend fun interestSignals(now: Instant): List<FloatArray> {
        interests.captureDeepReads(now.minus(INTEREST_LOOKBACK), embedder.modelId)
        return interests.signals(embedder.modelId)
    }

    private suspend fun vectorsFor(candidates: List<TriageCandidate>, now: Instant): Map<Long, FloatArray> {
        val vectors = candidates.mapNotNull { candidate -> candidate.vector?.let { candidate.entryId to it } }.toMap()
        val embedded = mutableMapOf<Long, FloatArray>()
        for (candidate in candidates.filter { it.vector == null }) {
            val vector = embedder.embed(storyText(candidate.title, candidate.preview)).getOrNull() ?: break
            embedded[candidate.entryId] = truncateAndNormalize(vector)
        }
        if (embedded.isNotEmpty()) stories.saveEmbeddings(embedded, embedder.modelId, now)
        return vectors + embedded
    }

    private suspend fun judge(
        candidates: List<Pair<TriageCandidate, Float?>>,
        maxPrompts: Int,
        now: Instant
    ): Judgement {
        val results = mutableListOf<ArticleTriage>()
        val batches = candidates.groupBy { it.first.feedUrl }.values.flatMap { it.chunked(ARTICLES_PER_PROMPT) }
        for (batch in batches.take(maxPrompts)) {
            val lines = batch.mapIndexed { index, (candidate, _) -> candidate.promptLine(index + 1) }
            val noise = assistant.findNoise(batch.first().first.feedTitle, lines)
                .getOrElse { return Judgement(results, it) }
            batch.forEachIndexed { index, (candidate, score) ->
                results += if (index + 1 in noise) {
                    candidate.triage(TriageLabel.NOISE, NoiseReason.MODEL, score, now)
                } else {
                    candidate.triage(TriageLabel.VALUABLE, null, score, now)
                }
            }
        }
        return Judgement(results, null)
    }

    private class Judgement(val results: List<ArticleTriage>, val error: Throwable?)
}

private fun TriageCandidate.hardNoise(rules: List<MuteRule>, ignoredUrls: Set<String>): NoiseReason? = when {
    rules.any { titleMatchesMuteKeywords(title, it.keywords) } -> NoiseReason.MUTE_RULE
    storyAlreadyRead -> NoiseReason.STORY_ALREADY_READ
    url in ignoredUrls -> NoiseReason.IGNORED_IN_LIST
    else -> null
}

private fun TriageCandidate.triage(label: TriageLabel, reason: NoiseReason?, score: Float?, now: Instant) =
    ArticleTriage(entryId, label, reason, score, now)

private fun TriageCandidate.promptLine(number: Int): String {
    val excerpt = preview?.replace(Regex("\\s+"), " ")?.trim()?.take(MAX_PREVIEW_CHARACTERS).orEmpty()
    return if (excerpt.isEmpty()) "$number. $title" else "$number. $title — $excerpt"
}
