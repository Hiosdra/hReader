package com.hiosdra.hreader.core.application.curation

import java.time.Instant
import java.time.LocalDate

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

data class DigestArticle(
    val entryId: Long,
    val title: String,
    val feedTitle: String,
    val url: String
)

data class DigestTopic(
    val title: String,
    val summary: String,
    val articles: List<DigestArticle>
)

data class DailyDigest(
    val date: LocalDate,
    val generatedAt: Instant,
    val articleCount: Int,
    val topics: List<DigestTopic>,
    val otherArticles: List<DigestArticle> = emptyList(),
    val reviewedAt: Instant? = null
) {
    val topicEntryIds: Set<Long> get() = topics.flatMap { it.articles }.mapTo(mutableSetOf()) { it.entryId }
    val entryIds: Set<Long> get() = topicEntryIds + otherArticles.map { it.entryId }
}

data class CurationState(
    val rules: List<MuteRule> = emptyList(),
    val proposals: List<MuteRuleProposal> = emptyList(),
    val rejectedRuleKeys: Set<String> = emptySet(),
    val lastSuggestionRunAt: Instant? = null,
    val digests: List<DailyDigest> = emptyList()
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

data class FeedVolume(
    val feedUrl: String,
    val articleCount: Int,
    val firstPublishedAt: Instant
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

data class DigestTopicDraft(
    val title: String,
    val summary: String,
    val articleNumbers: List<Int>
)
