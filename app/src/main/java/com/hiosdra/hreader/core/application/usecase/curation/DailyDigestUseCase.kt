package com.hiosdra.hreader.core.application.usecase.curation

import com.hiosdra.hreader.core.application.curation.DailyDigest
import com.hiosdra.hreader.core.application.curation.DigestArticle
import com.hiosdra.hreader.core.application.curation.DigestTopic
import com.hiosdra.hreader.core.application.curation.DigestTopicDraft
import com.hiosdra.hreader.core.application.curation.FeedTitleSample
import com.hiosdra.hreader.core.application.curation.FeedVolume
import com.hiosdra.hreader.core.application.curation.titleMatchesMuteKeywords
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import com.hiosdra.hreader.core.application.port.out.CurationStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

private val FEED_VOLUME_WINDOW: Duration = Duration.ofDays(7)
private const val QUIET_FEED_ARTICLES_PER_DAY = 5.0
private const val MIN_DIGEST_ARTICLES = 5
private const val MIN_NEW_ARTICLES_FOR_REFRESH = 5
private const val MAX_STORIES_PER_PROMPT = 50
private const val MAX_PROMPTS_PER_DIGEST = 3
private const val MAX_TITLES_SCANNED = 2_000
private const val MAX_TITLE_CHARACTERS = 100
private const val MAX_FEEDS_PER_LINE = 3
private const val KEPT_DIGEST_DAYS = 7

data class DigestDay(
    val digest: DailyDigest?,
    val newArticleCount: Int
)

class DailyDigestUseCase(
    private val store: CurationStore,
    private val articles: CurationArticleSource,
    private val assistant: CurationAssistant,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    fun observeDigests(): Flow<List<DailyDigest>> = store.observe().map { it.digests }.distinctUntilChanged()

    fun observeDigest(date: LocalDate): Flow<DailyDigest?> =
        observeDigests().map { digests -> digests.firstOrNull { it.date == date } }.distinctUntilChanged()

    fun observeUnread(entryIds: Collection<Long>): Flow<Set<Long>> = articles.observeUnread(entryIds)

    fun today(): LocalDate = LocalDate.now(clock)

    suspend fun refreshDueDigests(): List<CurationRunResult> {
        val today = today()
        return listOf(today.minusDays(1), today)
            .filter { date -> needsRefresh(digestFor(date), eligibleArticles(date)) }
            .map { date -> write(date) }
    }

    suspend fun day(date: LocalDate): DigestDay {
        val digest = digestFor(date)
        val covered = digest?.entryIds.orEmpty()
        val newArticles = if (digest == null) 0 else eligibleArticles(date).count { it.entryId !in covered }
        return DigestDay(digest, newArticles)
    }

    suspend fun write(date: LocalDate): CurationRunResult {
        val eligible = eligibleArticles(date)
        if (eligible.size < MIN_DIGEST_ARTICLES) return CurationRunResult.NotEnoughArticles
        val batches = eligible.groupByStory().chunked(MAX_STORIES_PER_PROMPT).take(MAX_PROMPTS_PER_DIGEST)
        val topics = mutableListOf<DigestTopic>()
        val assigned = mutableSetOf<Long>()
        var lastFailure: Throwable? = null
        for (batch in batches) {
            assistant.groupIntoTopics(batch.numberedLines())
                .onSuccess { drafts -> topics += drafts.mapNotNull { it.toTopic(batch, assigned) } }
                .onFailure { lastFailure = it }
        }
        if (topics.isEmpty()) {
            return CurationRunResult.Failed(lastFailure ?: IllegalStateException("No usable topics"))
        }
        val digest = DailyDigest(
            date = date,
            generatedAt = clock.instant(),
            articleCount = eligible.size,
            topics = topics,
            otherArticles = eligible.filterNot { it.entryId in assigned }.map { it.toDigestArticle() }
        )
        store.update { state ->
            val others = state.digests.filterNot { it.date == date }
            state.copy(digests = (others + digest).sortedByDescending { it.date }.take(KEPT_DIGEST_DAYS))
        }
        return CurationRunResult.Completed(topics.size)
    }

    suspend fun markTopicsRead(date: LocalDate, entryIds: Set<Long>, markReviewed: Boolean): Set<Long> {
        val digest = digestFor(date) ?: return emptySet()
        val targets = entryIds intersect digest.topicEntryIds
        val changed = if (targets.isEmpty()) emptySet() else articles.markRead(targets)
        if (markReviewed) setReviewedAt(date, clock.instant())
        return changed
    }

    suspend fun undoMarkRead(date: LocalDate, entryIds: Set<Long>, reopen: Boolean) {
        if (entryIds.isNotEmpty()) articles.markUnread(entryIds)
        if (reopen) setReviewedAt(date, null)
    }

    private fun digestFor(date: LocalDate): DailyDigest? = store.current().digests.firstOrNull { it.date == date }

    private fun setReviewedAt(date: LocalDate, reviewedAt: Instant?) {
        store.update { state ->
            state.copy(digests = state.digests.map { if (it.date == date) it.copy(reviewedAt = reviewedAt) else it })
        }
    }

    private fun needsRefresh(digest: DailyDigest?, eligible: List<FeedTitleSample>): Boolean {
        if (eligible.size < MIN_DIGEST_ARTICLES) return false
        digest ?: return true
        val covered = digest.entryIds
        return eligible.count { it.entryId !in covered } >= MIN_NEW_ARTICLES_FOR_REFRESH
    }

    private suspend fun eligibleArticles(date: LocalDate): List<FeedTitleSample> {
        val zone = clock.zone
        val start = date.atStartOfDay(zone).toInstant()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant()
        val now = clock.instant()
        val busyFeeds = articles.feedVolumesSince(now.minus(FEED_VOLUME_WINDOW))
            .filter { it.articlesPerDay(now) >= QUIET_FEED_ARTICLES_PER_DAY }
            .mapTo(mutableSetOf()) { it.feedUrl }
        val rules = store.current().rules
        return articles.titlesPublishedBetween(start, end, MAX_TITLES_SCANNED)
            .filter { it.feedUrl in busyFeeds }
            .filterNot { sample ->
                rules.any { it.feedUrl == sample.feedUrl && titleMatchesMuteKeywords(sample.title, it.keywords) }
            }
            .sortedByDescending { it.publishedAt }
    }
}

internal fun FeedVolume.articlesPerDay(now: Instant): Double {
    val windowDays = FEED_VOLUME_WINDOW.toHours() / HOURS_PER_DAY
    val observedDays = (Duration.between(firstPublishedAt, now).toHours() / HOURS_PER_DAY).coerceIn(1.0, windowDays)
    return articleCount / observedDays
}

private const val HOURS_PER_DAY = 24.0

private fun List<FeedTitleSample>.groupByStory(): List<List<FeedTitleSample>> =
    groupBy { sample -> sample.storyId?.let { "story-$it" } ?: "entry-${sample.entryId}" }.values.toList()

private fun List<List<FeedTitleSample>>.numberedLines(): List<String> = mapIndexed { index, story ->
    val feeds = story.map { it.feedTitle }.distinct().take(MAX_FEEDS_PER_LINE).joinToString(", ")
    "${index + 1}. [$feeds] ${story.first().title.take(MAX_TITLE_CHARACTERS)}"
}

private fun DigestTopicDraft.toTopic(batch: List<List<FeedTitleSample>>, assigned: MutableSet<Long>): DigestTopic? {
    if (title.isBlank()) return null
    val topicArticles = articleNumbers.distinct()
        .mapNotNull { number -> batch.getOrNull(number - 1) }
        .flatten()
        .filter { assigned.add(it.entryId) }
        .map { it.toDigestArticle() }
    if (topicArticles.isEmpty()) return null
    return DigestTopic(title.trim(), summary.trim(), topicArticles)
}

private fun FeedTitleSample.toDigestArticle() = DigestArticle(entryId, title, feedTitle, url)
