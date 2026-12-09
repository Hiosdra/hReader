package com.hiosdra.hreader.core.application.curation

import java.time.Instant

data class MuteRule(
    val id: String,
    val feedUrl: String,
    val feedTitle: String,
    val name: String,
    val keywords: List<String>,
    val createdAt: Instant
)

data class MuteRuleProposal(
    val id: String,
    val feedUrl: String,
    val feedTitle: String,
    val name: String,
    val keywords: List<String>,
    val reason: String,
    val examples: List<String>,
    val matchingCount: Int,
    val sampleSize: Int,
    val proposedAt: Instant
)

data class CurationState(
    val rules: List<MuteRule> = emptyList(),
    val proposals: List<MuteRuleProposal> = emptyList(),
    val rejectedRuleKeys: Set<String> = emptySet(),
    val lastSuggestionRunAt: Instant? = null
)

data class FeedTitleSample(
    val entryId: Long,
    val feedUrl: String,
    val feedTitle: String,
    val url: String,
    val title: String,
    val publishedAt: Instant,
    val storyId: Long? = null
)

data class TitleForSuggestion(
    val title: String,
    val opened: Boolean
)

data class SuggestedMuteRule(
    val name: String,
    val keywords: List<String>,
    val reason: String
)
