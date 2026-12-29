package com.hiosdra.hreader.core.application.usecase.curation

import com.hiosdra.hreader.core.application.curation.CurationState
import com.hiosdra.hreader.core.application.curation.FeedTitleSample
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.curation.MuteRuleProposal
import com.hiosdra.hreader.core.application.curation.SuggestedMuteRule
import com.hiosdra.hreader.core.application.curation.TitleForSuggestion
import com.hiosdra.hreader.core.application.curation.muteRuleKey
import com.hiosdra.hreader.core.application.curation.normalizeMuteKeywords
import com.hiosdra.hreader.core.application.curation.titleMatchesMuteKeywords
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import com.hiosdra.hreader.core.application.port.out.CurationStore
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryStore
import com.hiosdra.hreader.core.application.port.out.SmartFeaturesPreferences
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID

private val SUGGESTION_WINDOW: Duration = Duration.ofDays(7)
private val SUGGESTION_INTERVAL: Duration = Duration.ofDays(7)
private const val MIN_FEED_TITLES_FOR_SUGGESTIONS = 15
private const val MAX_FEEDS_PER_SUGGESTION_RUN = 4
private const val MAX_TITLES_PER_FEED_PROMPT = 70
private const val MIN_RULE_MATCHES = 3
private const val MIN_RULE_MATCH_SHARE = 0.1
private const val MAX_PENDING_PROPOSALS = 12
private const val MAX_PROPOSAL_EXAMPLES = 3
private const val MAX_TITLES_SCANNED = 2_000
private const val MAX_TITLE_CHARACTERS = 100

sealed interface CurationRunResult {
    data class Completed(val count: Int) : CurationRunResult
    data object NotEnoughArticles : CurationRunResult
    data class Failed(val error: Throwable) : CurationRunResult
}

class CurationUseCase(
    private val store: CurationStore,
    private val articles: CurationArticleSource,
    private val assistant: CurationAssistant,
    private val history: ReadingHistoryStore,
    private val smartFeatures: SmartFeaturesPreferences,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    fun observe(): Flow<CurationState> = store.observe()

    fun suggestionsEnabled(): Boolean = smartFeatures.areSmartFeaturesEnabled()

    fun suggestionsAreDue(): Boolean {
        if (!suggestionsEnabled()) return false
        val lastRun = store.current().lastSuggestionRunAt ?: return true
        return !lastRun.plus(SUGGESTION_INTERVAL).isAfter(clock.instant())
    }

    suspend fun suggestMuteRules(): CurationRunResult {
        val now = clock.instant()
        val since = now.minus(SUGGESTION_WINDOW)
        val samples = articles.titlesSince(since, MAX_TITLES_SCANNED)
        val opened = history.openedArticleUrls(since)
        val busyFeeds = samples.groupBy { it.feedUrl }
            .filterValues { it.size >= MIN_FEED_TITLES_FOR_SUGGESTIONS }
            .entries
            .sortedByDescending { it.value.size }
            .take(MAX_FEEDS_PER_SUGGESTION_RUN)
        if (busyFeeds.isEmpty()) {
            store.update { it.copy(lastSuggestionRunAt = now) }
            return CurationRunResult.NotEnoughArticles
        }
        val proposals = mutableListOf<MuteRuleProposal>()
        var lastFailure: Throwable? = null
        for ((feedUrl, feedSamples) in busyFeeds) {
            val prompt = feedSamples.take(MAX_TITLES_PER_FEED_PROMPT).map { sample ->
                TitleForSuggestion(sample.title.take(MAX_TITLE_CHARACTERS), sample.url in opened)
            }
            assistant.suggestMuteRules(feedSamples.first().feedTitle, prompt)
                .onFailure { lastFailure = it }
                .getOrNull()
                ?.mapNotNull { suggestion -> validate(suggestion, feedUrl, feedSamples, opened, now) }
                ?.let(proposals::addAll)
        }
        if (proposals.isEmpty() && lastFailure != null) return CurationRunResult.Failed(lastFailure!!)
        val stored = store.update { state ->
            val knownKeys = state.rejectedRuleKeys +
                state.rules.map { muteRuleKey(it.feedUrl, it.keywords) } +
                state.proposals.map { muteRuleKey(it.feedUrl, it.keywords) }
            val fresh = proposals
                .filter { muteRuleKey(it.feedUrl, it.keywords) !in knownKeys }
                .distinctBy { muteRuleKey(it.feedUrl, it.keywords) }
            state.copy(
                proposals = (fresh + state.proposals).take(MAX_PENDING_PROPOSALS),
                lastSuggestionRunAt = now
            )
        }
        return CurationRunResult.Completed(stored.proposals.size)
    }

    suspend fun acceptProposal(proposalId: String): Int {
        val proposal = store.current().proposals.firstOrNull { it.id == proposalId } ?: return 0
        store.update { state ->
            state.copy(
                proposals = state.proposals.filterNot { it.id == proposalId },
                rules = state.rules + MuteRule(
                    id = proposal.id,
                    feedUrl = proposal.feedUrl,
                    feedTitle = proposal.feedTitle,
                    name = proposal.name,
                    keywords = proposal.keywords,
                    createdAt = clock.instant()
                )
            )
        }
        return articles.markMatchingUnreadAsRead(proposal.feedUrl, proposal.keywords)
    }

    fun rejectProposal(proposalId: String) {
        store.update { state ->
            val proposal = state.proposals.firstOrNull { it.id == proposalId } ?: return@update state
            state.copy(
                proposals = state.proposals.filterNot { it.id == proposalId },
                rejectedRuleKeys = state.rejectedRuleKeys + muteRuleKey(proposal.feedUrl, proposal.keywords)
            )
        }
    }

    fun removeRule(ruleId: String) {
        store.update { state -> state.copy(rules = state.rules.filterNot { it.id == ruleId }) }
    }

    private fun validate(
        suggestion: SuggestedMuteRule,
        feedUrl: String,
        feedSamples: List<FeedTitleSample>,
        opened: Set<String>,
        now: Instant
    ): MuteRuleProposal? {
        val keywords = normalizeMuteKeywords(suggestion.keywords)
        if (keywords.isEmpty() || suggestion.name.isBlank()) return null
        val matching = feedSamples.filter { titleMatchesMuteKeywords(it.title, keywords) }
        if (matching.any { it.url in opened }) return null
        if (matching.size < MIN_RULE_MATCHES) return null
        if (matching.size < feedSamples.size * MIN_RULE_MATCH_SHARE) return null
        if (matching.size == feedSamples.size) return null
        return MuteRuleProposal(
            id = UUID.randomUUID().toString(),
            feedUrl = feedUrl,
            feedTitle = feedSamples.first().feedTitle,
            name = suggestion.name.trim(),
            keywords = keywords,
            reason = suggestion.reason.trim(),
            examples = matching.take(MAX_PROPOSAL_EXAMPLES).map { it.title },
            matchingCount = matching.size,
            sampleSize = feedSamples.size,
            proposedAt = now
        )
    }
}
