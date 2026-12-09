package com.hiosdra.hreader.core.application.history

import java.time.Duration
import java.time.Instant

enum class ArticleOpenSource {
    LIST,
    PAGER
}

enum class ArticleInteraction {
    MARKED_READ,
    MARKED_UNREAD,
    MARKED_READ_IN_BULK,
    MARKED_READ_UP_TO,
    SHARED,
    OPENED_IN_BROWSER,
    OPENED_THROUGH_PAYWALL_BYPASS,
    OPENED_WEB_VIEW,
    LISTENED_ALOUD,
    AI_OVERVIEW_REQUESTED,
    AI_SUMMARY_REQUESTED,
    CREDIBILITY_REQUESTED,
    MARKED_READ_AS_NOISE,
    NOISE_READ_UNDONE,
    KEPT_FROM_NOISE,
    OPENED_FROM_TRIAGE_INTEREST,
    OPENED_FROM_TRIAGE_VALUABLE,
    OPENED_FROM_TRIAGE_NOISE
}

data class ReadingSession(
    val entryId: Long,
    val source: ArticleOpenSource,
    val startedAt: Instant,
    val endedAt: Instant,
    val activeDuration: Duration,
    val startProgress: Float,
    val maxProgress: Float,
    val endProgress: Float
)

data class ReadingHistorySummary(
    val sessionCount: Int = 0,
    val impressionCount: Int = 0,
    val interactionCount: Int = 0,
    val interestSignalCount: Int = 0,
    val since: Instant? = null
) {
    val isEmpty: Boolean
        get() = sessionCount == 0 && impressionCount == 0 && interactionCount == 0 && interestSignalCount == 0
}

val READING_HISTORY_RETENTION: Duration = Duration.ofDays(365)

fun readingHistoryRetentionCutoff(now: Instant): Instant = now.minus(READING_HISTORY_RETENTION)
