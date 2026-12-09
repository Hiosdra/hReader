package com.hiosdra.hreader.core.application.triage

import java.time.Instant

enum class TriageLabel { INTEREST, VALUABLE, NOISE }

enum class NoiseReason { MUTE_RULE, STORY_ALREADY_READ, IGNORED_IN_LIST, MODEL }

data class ArticleTriage(
    val entryId: Long,
    val label: TriageLabel,
    val noiseReason: NoiseReason?,
    val interestScore: Float?,
    val classifiedAt: Instant
)

class TriageCandidate(
    val entryId: Long,
    val feedUrl: String,
    val feedTitle: String,
    val url: String,
    val title: String,
    val preview: String?,
    val storyAlreadyRead: Boolean,
    val vector: FloatArray?
)

data class TriageItem(
    val entryId: Long,
    val title: String,
    val publishedAt: Instant,
    val label: TriageLabel?,
    val noiseReason: NoiseReason?,
    val interestScore: Float?
)

data class TriageFeed(
    val feedId: Long,
    val feedUrl: String,
    val title: String
)
