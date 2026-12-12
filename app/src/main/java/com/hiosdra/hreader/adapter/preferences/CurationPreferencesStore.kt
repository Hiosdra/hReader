package com.hiosdra.hreader.adapter.preferences

import com.hiosdra.hreader.core.application.curation.CurationState
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.curation.MuteRuleProposal
import com.hiosdra.hreader.core.application.port.out.CurationStore
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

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
    val lastSuggestionRunAt: Long? = null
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

private fun CurationState.toJson() = CurationStateJson(
    rules = rules.map { MuteRuleJson(it.id, it.feedUrl, it.feedTitle, it.name, it.keywords, it.createdAt.toEpochMilli()) },
    proposals = proposals.map {
        MuteRuleProposalJson(
            it.id, it.feedUrl, it.feedTitle, it.name, it.keywords, it.reason, it.examples,
            it.matchingCount, it.sampleSize, it.proposedAt.toEpochMilli()
        )
    },
    rejectedRuleKeys = rejectedRuleKeys.sorted(),
    lastSuggestionRunAt = lastSuggestionRunAt?.toEpochMilli()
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
    lastSuggestionRunAt = lastSuggestionRunAt?.let(Instant::ofEpochMilli)
)
