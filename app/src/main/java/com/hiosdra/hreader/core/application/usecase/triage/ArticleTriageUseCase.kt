package com.hiosdra.hreader.core.application.usecase.triage

import com.hiosdra.hreader.core.application.ai.GemmaModelNotInstalledException
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.curation.titleMatchesMuteKeywords
import com.hiosdra.hreader.core.application.history.ArticleInteraction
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
import com.hiosdra.hreader.core.application.triage.InterestProgress
import com.hiosdra.hreader.core.application.triage.MIN_INTEREST_SIGNALS
import com.hiosdra.hreader.core.application.triage.NoiseReason
import com.hiosdra.hreader.core.application.triage.TriageCandidate
import com.hiosdra.hreader.core.application.triage.TriageFeed
import com.hiosdra.hreader.core.application.triage.TriageItem
import com.hiosdra.hreader.core.application.triage.TriageLabel
import com.hiosdra.hreader.core.application.triage.TriageStats
import com.hiosdra.hreader.core.application.triage.calibratedInterestThreshold
import com.hiosdra.hreader.core.application.usecase.history.ReadingHistoryUseCase
import com.hiosdra.hreader.core.application.triage.interestScore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import java.time.Instant

val TRIAGE_LOOKBACK: Duration = Duration.ofDays(14)
val INTEREST_LOOKBACK: Duration = Duration.ofDays(180)
val TRIAGE_STATS_WINDOW: Duration = Duration.ofDays(30)
val IGNORED_MIN_SPAN: Duration = Duration.ofHours(12)
const val IGNORED_AFTER_IMPRESSIONS = 4
const val ARTICLES_PER_PROMPT = 30
const val MAX_PROMPTS_PER_RUN = 8
const val MAX_DEEP_READ_BACKFILL = 60
const val KEPT_EXAMPLES_PER_PROMPT = 8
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
    private val historyWrites: ReadingHistoryUseCase,
    private val clock: Clock = Clock.systemUTC(),
    private val computation: CoroutineDispatcher = Dispatchers.Default
) {
    fun observeFeed(feedId: Long): Flow<List<TriageItem>> = source.observeFeed(feedId)

    suspend fun feed(feedId: Long): TriageFeed? = source.feed(feedId)

    suspend fun markRead(entryIds: Collection<Long>): Set<Long> = articles.markRead(entryIds)

    suspend fun markUnread(entryIds: Collection<Long>) = articles.markUnread(entryIds)

    suspend fun keep(item: TriageItem) {
        source.save(
            listOf(ArticleTriage(item.entryId, TriageLabel.VALUABLE, null, item.interestScore, clock.instant(), kept = true))
        )
    }

    suspend fun restore(item: TriageItem) {
        val label = item.label ?: return
        source.save(
            listOf(ArticleTriage(item.entryId, label, item.noiseReason, item.interestScore, clock.instant(), item.kept))
        )
    }

    suspend fun interestProgress(): InterestProgress {
        if (!embedder.isAvailable()) return InterestProgress(false, 0, MIN_INTEREST_SIGNALS)
        return InterestProgress(true, interests.signalCount(embedder.modelId), MIN_INTEREST_SIGNALS)
    }

    suspend fun stats(): TriageStats {
        val counts = history.interactionCounts(TRIAGE_INTERACTIONS, clock.instant().minus(TRIAGE_STATS_WINDOW))
        return TriageStats(
            noiseMarkedRead = counts[ArticleInteraction.MARKED_READ_AS_NOISE] ?: 0,
            noiseReadUndone = counts[ArticleInteraction.NOISE_READ_UNDONE] ?: 0,
            keptFromNoise = counts[ArticleInteraction.KEPT_FROM_NOISE] ?: 0,
            openedInterest = counts[ArticleInteraction.OPENED_FROM_TRIAGE_INTEREST] ?: 0,
            openedValuable = counts[ArticleInteraction.OPENED_FROM_TRIAGE_VALUABLE] ?: 0,
            openedNoise = counts[ArticleInteraction.OPENED_FROM_TRIAGE_NOISE] ?: 0
        )
    }

    suspend fun classifyPending(feedUrl: String? = null, maxPrompts: Int = MAX_PROMPTS_PER_RUN): TriageRunResult {
        val now = clock.instant()
        source.deleteOrphans()
        val profile = if (embedder.isAvailable()) interestProfile(now) else InterestProfile.NONE
        val candidates = source.pendingCandidates(
            since = now.minus(TRIAGE_LOOKBACK),
            modelId = embedder.modelId,
            limit = MAX_CANDIDATES,
            feedUrl = feedUrl
        )
        if (candidates.isEmpty()) return TriageRunResult.Classified(0, 0)
        val vectors = if (profile.ready) vectorsFor(candidates.filter { it.mayBecomeInterest }, now) else emptyMap()
        val checkable = candidates.filterNot { it.kept }
        val ignored = history.ignoredInList(checkable.map { it.url }, IGNORED_AFTER_IMPRESSIONS, IGNORED_MIN_SPAN)
        val rules = curation.current().rules.groupBy { it.feedUrl }
        val decided = mutableListOf<ArticleTriage>()
        val rechecked = mutableListOf<ArticleTriage>()
        val toJudge = mutableListOf<Pair<TriageCandidate, Float?>>()
        val scores = withContext(computation) {
            vectors.mapValues { (_, vector) -> interestScore(vector, profile.signals) }
        }
        candidates.forEach { candidate ->
            val score = scores[candidate.entryId]
            val interesting = score != null && score >= profile.threshold
            val noise = if (candidate.kept) null else candidate.hardNoise(rules[candidate.feedUrl].orEmpty(), ignored)
            val currentLabel = candidate.currentLabel
            if (currentLabel != null) {
                when {
                    noise != null -> decided += candidate.triage(TriageLabel.NOISE, noise, score, now)
                    interesting && currentLabel == TriageLabel.VALUABLE ->
                        decided += candidate.triage(TriageLabel.INTEREST, null, score, now)
                    else -> rechecked += candidate.triage(currentLabel, null, score ?: candidate.currentScore, now)
                }
                return@forEach
            }
            when {
                noise != null -> decided += candidate.triage(TriageLabel.NOISE, noise, score, now)
                interesting -> decided += candidate.triage(TriageLabel.INTEREST, null, score, now)
                else -> toJudge += candidate to score
            }
        }
        source.saveClassified(decided + rechecked)
        val judged = judge(toJudge, maxPrompts, now)
        val classified = decided.size + judged.count
        val error = judged.error
        if (error != null && error !is GemmaModelNotInstalledException) return TriageRunResult.Failed(classified, error)
        return TriageRunResult.Classified(
            count = classified,
            pendingModel = toJudge.size - judged.count,
            modelMissing = error is GemmaModelNotInstalledException
        )
    }

    private suspend fun interestProfile(now: Instant): InterestProfile {
        val since = now.minus(INTEREST_LOOKBACK)
        backfillDeepReadEmbeddings(since, now)
        historyWrites.captureInterestSignals { interests.captureDeepReads(since, embedder.modelId) }
        val signals = interests.signals(embedder.modelId)
        if (signals.size < MIN_INTEREST_SIGNALS) return InterestProfile(signals, 1f)
        return InterestProfile(signals, withContext(computation) { calibratedInterestThreshold(signals) })
    }

    private suspend fun backfillDeepReadEmbeddings(since: Instant, now: Instant) {
        val missing = interests.deepReadsMissingEmbedding(since, embedder.modelId, MAX_DEEP_READ_BACKFILL)
        val embedded = mutableMapOf<Long, FloatArray>()
        for (article in missing) {
            val vector = embedder.embed(storyText(article.title, article.preview)).getOrNull() ?: break
            embedded[article.entryId] = truncateAndNormalize(vector)
        }
        if (embedded.isNotEmpty()) stories.saveEmbeddings(embedded, embedder.modelId, now)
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
        var count = 0
        val batches = candidates.groupBy { it.first.feedUrl }.values.flatMap { it.chunked(ARTICLES_PER_PROMPT) }
        val keptByFeed = mutableMapOf<String, List<String>>()
        for (batch in batches.take(maxPrompts)) {
            val feed = batch.first().first
            val kept = keptByFeed.getOrPut(feed.feedUrl) { keptTitles(feed.feedUrl) }
            val lines = batch.mapIndexed { index, (candidate, _) -> candidate.promptLine(index + 1) }
            val noise = assistant.findNoise(feed.feedTitle, lines, kept).getOrElse { return Judgement(count, it) }
            val results = batch.mapIndexed { index, (candidate, score) ->
                if (index + 1 in noise) {
                    candidate.triage(TriageLabel.NOISE, NoiseReason.MODEL, score, now)
                } else {
                    candidate.triage(TriageLabel.VALUABLE, null, score, now)
                }
            }
            source.saveClassified(results)
            count += results.size
        }
        return Judgement(count, null)
    }

    private suspend fun keptTitles(feedUrl: String): List<String> {
        val stored = source.keptTitles(feedUrl, KEPT_EXAMPLES_PER_PROMPT)
        val remembered = history.recentInteractionTitles(feedUrl, ArticleInteraction.KEPT_FROM_NOISE, KEPT_EXAMPLES_PER_PROMPT)
        return (stored + remembered).distinct().take(KEPT_EXAMPLES_PER_PROMPT)
    }

    private class Judgement(val count: Int, val error: Throwable?)

    private class InterestProfile(val signals: List<FloatArray>, val threshold: Float) {
        val ready: Boolean
            get() = signals.size >= MIN_INTEREST_SIGNALS

        companion object {
            val NONE = InterestProfile(emptyList(), 1f)
        }
    }

    private companion object {
        val TRIAGE_INTERACTIONS = listOf(
            ArticleInteraction.MARKED_READ_AS_NOISE,
            ArticleInteraction.NOISE_READ_UNDONE,
            ArticleInteraction.KEPT_FROM_NOISE,
            ArticleInteraction.OPENED_FROM_TRIAGE_INTEREST,
            ArticleInteraction.OPENED_FROM_TRIAGE_VALUABLE,
            ArticleInteraction.OPENED_FROM_TRIAGE_NOISE
        )
    }
}

private fun TriageCandidate.hardNoise(rules: List<MuteRule>, ignoredUrls: Set<String>): NoiseReason? = when {
    rules.any { titleMatchesMuteKeywords(title, it.keywords) } -> NoiseReason.MUTE_RULE
    storyAlreadyRead -> NoiseReason.STORY_ALREADY_READ
    url in ignoredUrls -> NoiseReason.IGNORED_IN_LIST
    else -> null
}

private val TriageCandidate.mayBecomeInterest: Boolean
    get() = currentLabel == null || currentLabel == TriageLabel.VALUABLE

private fun TriageCandidate.triage(label: TriageLabel, reason: NoiseReason?, score: Float?, now: Instant) =
    ArticleTriage(entryId, label, reason, score, now, kept)

private fun TriageCandidate.promptLine(number: Int): String {
    val excerpt = preview?.replace(Regex("\\s+"), " ")?.trim()?.take(MAX_PREVIEW_CHARACTERS).orEmpty()
    return if (excerpt.isEmpty()) "$number. $title" else "$number. $title — $excerpt"
}
