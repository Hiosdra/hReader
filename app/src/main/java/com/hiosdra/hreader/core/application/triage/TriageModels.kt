package com.hiosdra.hreader.core.application.triage

import java.time.Instant

enum class TriageLabel { INTEREST, VALUABLE, NOISE }

enum class NoiseReason { MUTE_RULE, STORY_ALREADY_READ, IGNORED_IN_LIST, MODEL }

data class ArticleTriage(
    val entryId: Long,
    val label: TriageLabel,
    val noiseReason: NoiseReason?,
    val interestScore: Float?,
    val classifiedAt: Instant,
    val kept: Boolean = false
)

class TriageCandidate(
    val entryId: Long,
    val feedUrl: String,
    val feedTitle: String,
    val url: String,
    val title: String,
    val preview: String?,
    val storyAlreadyRead: Boolean,
    val vector: FloatArray?,
    val currentLabel: TriageLabel? = null,
    val kept: Boolean = false
)

data class TriageItem(
    val entryId: Long,
    val title: String,
    val publishedAt: Instant,
    val label: TriageLabel?,
    val noiseReason: NoiseReason?,
    val interestScore: Float?,
    val kept: Boolean = false
)

data class TriageFeed(
    val feedId: Long,
    val feedUrl: String,
    val title: String
)

data class FeedNoise(val feedId: Long, val title: String, val count: Int)

data class InterestProgress(val available: Boolean, val signals: Int, val required: Int) {
    val ready: Boolean
        get() = available && signals >= required
}

data class TriageStats(
    val noiseMarkedRead: Int,
    val noiseReadUndone: Int,
    val keptFromNoise: Int,
    val openedInterest: Int,
    val openedValuable: Int,
    val openedNoise: Int
) {
    val isEmpty: Boolean
        get() = noiseMarkedRead + keptFromNoise + openedInterest + openedValuable + openedNoise == 0
}
