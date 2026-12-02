package com.hiosdra.hreader.adapter.preferences

import com.hiosdra.hreader.core.application.curation.CurationState
import com.hiosdra.hreader.core.application.curation.DailyDigest
import com.hiosdra.hreader.core.application.curation.DigestArticle
import com.hiosdra.hreader.core.application.curation.DigestTopic
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.curation.MuteRuleProposal
import com.hiosdra.hreader.core.application.port.out.CurationStore
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

internal class CurationPreferencesStore(
    private val storage: PreferenceStorage,
    moshi: Moshi
) : CurationStore {
    private val adapter = moshi.adapter(CurationStateJson::class.java)
    private val lock = Any()

    override fun current(): CurationState = decode(storage.get(CurationPreferenceKeys.curationState))

    override fun observe(): Flow<CurationState> =
        storage.observe(CurationPreferenceKeys.curationState).map(::decode)

    override fun update(transform: (CurationState) -> CurationState): CurationState = synchronized(lock) {
        val current = current()
        val next = transform(current)
        if (next == current) return next
        val encoded = adapter.toJson(next.toJson())
        storage.update { this[CurationPreferenceKeys.curationState] = encoded }
        next
    }

    private fun decode(json: String?): CurationState {
        if (json.isNullOrBlank()) return CurationState()
        return runCatching { adapter.fromJson(json)?.toState() }.getOrNull() ?: CurationState()
    }
}

@JsonClass(generateAdapter = true)
internal data class CurationStateJson(
    val rules: List<MuteRuleJson> = emptyList(),
    val proposals: List<MuteRuleProposalJson> = emptyList(),
    val rejectedRuleKeys: List<String> = emptyList(),
    val lastSuggestionRunAt: Long? = null,
    val digests: List<DailyDigestJson> = emptyList()
)

@JsonClass(generateAdapter = true)
internal data class MuteRuleJson(
    val id: String,
    val feedUrl: String,
    val feedTitle: String,
    val name: String,
    val keywords: List<String>,
    val createdAt: Long
)

@JsonClass(generateAdapter = true)
internal data class MuteRuleProposalJson(
    val id: String,
    val feedUrl: String,
    val feedTitle: String,
    val name: String,
    val keywords: List<String>,
    val reason: String,
    val examples: List<String>,
    val matchingCount: Int,
    val sampleSize: Int,
    val proposedAt: Long
)

@JsonClass(generateAdapter = true)
internal data class DailyDigestJson(
    val date: String,
    val generatedAt: Long,
    val articleCount: Int,
    val topics: List<DigestTopicJson>,
    val otherArticles: List<DigestArticleJson> = emptyList(),
    val reviewedAt: Long? = null
)

@JsonClass(generateAdapter = true)
internal data class DigestTopicJson(
    val title: String,
    val summary: String,
    val articles: List<DigestArticleJson>
)

@JsonClass(generateAdapter = true)
internal data class DigestArticleJson(
    val entryId: Long,
    val title: String,
    val feedTitle: String,
    val url: String
)

private fun CurationState.toJson() = CurationStateJson(
    rules = rules.map { MuteRuleJson(it.id, it.feedUrl, it.feedTitle, it.name, it.keywords, it.createdAt.toEpochMilli()) },
    proposals = proposals.map {
        MuteRuleProposalJson(
            it.id, it.feedUrl, it.feedTitle, it.name, it.keywords, it.reason, it.examples,
            it.matchingCount, it.sampleSize, it.proposedAt.toEpochMilli()
        )
    },
    rejectedRuleKeys = rejectedRuleKeys.sorted(),
    lastSuggestionRunAt = lastSuggestionRunAt?.toEpochMilli(),
    digests = digests.map { digest ->
        DailyDigestJson(
            date = digest.date.toString(),
            generatedAt = digest.generatedAt.toEpochMilli(),
            articleCount = digest.articleCount,
            topics = digest.topics.map { topic ->
                DigestTopicJson(
                    title = topic.title,
                    summary = topic.summary,
                    articles = topic.articles.map { it.toJson() }
                )
            },
            otherArticles = digest.otherArticles.map { it.toJson() },
            reviewedAt = digest.reviewedAt?.toEpochMilli()
        )
    }
)

private fun CurationStateJson.toState() = CurationState(
    rules = rules.map { MuteRule(it.id, it.feedUrl, it.feedTitle, it.name, it.keywords, Instant.ofEpochMilli(it.createdAt)) },
    proposals = proposals.map {
        MuteRuleProposal(
            it.id, it.feedUrl, it.feedTitle, it.name, it.keywords, it.reason, it.examples,
            it.matchingCount, it.sampleSize, Instant.ofEpochMilli(it.proposedAt)
        )
    },
    rejectedRuleKeys = rejectedRuleKeys.toSet(),
    lastSuggestionRunAt = lastSuggestionRunAt?.let(Instant::ofEpochMilli),
    digests = digests.map { digest ->
        DailyDigest(
            date = LocalDate.parse(digest.date),
            generatedAt = Instant.ofEpochMilli(digest.generatedAt),
            articleCount = digest.articleCount,
            topics = digest.topics.map { topic ->
                DigestTopic(
                    title = topic.title,
                    summary = topic.summary,
                    articles = topic.articles.map { it.toArticle() }
                )
            },
            otherArticles = digest.otherArticles.map { it.toArticle() },
            reviewedAt = digest.reviewedAt?.let(Instant::ofEpochMilli)
        )
    }
)

private fun DigestArticle.toJson() = DigestArticleJson(entryId, title, feedTitle, url)

private fun DigestArticleJson.toArticle() = DigestArticle(entryId, title, feedTitle, url)
