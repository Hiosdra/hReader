package com.hiosdra.hreader.adapter.ai.gemma

import com.hiosdra.hreader.adapter.ai.common.jsonObjectCandidates
import com.hiosdra.hreader.core.application.curation.DigestTopicDraft
import com.hiosdra.hreader.core.application.curation.SuggestedMuteRule
import com.hiosdra.hreader.core.application.curation.TitleForSuggestion
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.Locale

private const val MAX_JSON_CANDIDATES = 3
private const val MUTE_RULES_MAX_OUTPUT_TOKENS = 500
private const val DIGEST_MAX_OUTPUT_TOKENS = 1_100
private const val CURATION_TEMPERATURE = 0.2
private const val OPENED_MARKER = "[OPENED] "

private const val SYSTEM_PROMPT =
    "You help one person keep up with their RSS feeds without reading everything. " +
        "You answer with a single JSON object and nothing else."

class CurationParseException(message: String) : Exception(message)

class GemmaCurationAssistant(
    private val engine: GemmaInferenceEngine,
    moshi: Moshi,
    private val language: () -> String = { Locale.getDefault().getDisplayLanguage(Locale.ENGLISH) }
) : CurationAssistant {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    ).lenient()

    override suspend fun suggestMuteRules(
        feedTitle: String,
        titles: List<TitleForSuggestion>
    ): Result<List<SuggestedMuteRule>> = engine.generate(
        systemPrompt = SYSTEM_PROMPT,
        userPrompt = muteRulesPrompt(feedTitle, titles),
        maxOutputTokens = MUTE_RULES_MAX_OUTPUT_TOKENS,
        temperature = CURATION_TEMPERATURE
    ).mapCatching(::parseMuteRules)

    override suspend fun groupIntoTopics(numberedTitles: List<String>): Result<List<DigestTopicDraft>> =
        engine.generate(
            systemPrompt = SYSTEM_PROMPT,
            userPrompt = digestPrompt(numberedTitles),
            maxOutputTokens = DIGEST_MAX_OUTPUT_TOKENS,
            temperature = CURATION_TEMPERATURE
        ).mapCatching(::parseTopics)

    internal fun muteRulesPrompt(feedTitle: String, titles: List<TitleForSuggestion>): String = buildString {
        appendLine("Feed: $feedTitle")
        appendLine(
            "Below are this feed's article titles from the last week. Titles marked ${OPENED_MARKER.trim()} " +
                "were opened by the person; every other title was skipped."
        )
        appendLine(
            "Propose at most 3 mute rules that would hide groups of skipped, low-value articles, " +
                "for example deals, sponsored posts or repeated rumours. A rule is a short list of keywords " +
                "or phrases copied exactly from the titles; an article is muted when its title contains any " +
                "of them. A rule must not match any opened title. Prefer specific phrases to common words."
        )
        appendLine(
            "Answer with JSON only: {\"rules\":[{\"name\":\"short label\",\"keywords\":[\"phrase\"]," +
                "\"reason\":\"one sentence\"}]}. Write name and reason in ${language()}."
        )
        appendLine("Titles:")
        titles.forEach { title ->
            append("- ")
            if (title.opened) append(OPENED_MARKER)
            appendLine(title.title)
        }
    }

    internal fun digestPrompt(numberedTitles: List<String>): String = buildString {
        appendLine(
            "Below are numbered article titles published in the last 24 hours, each with its feed in brackets."
        )
        appendLine(
            "Group them into at most 8 topics that tell the person what happened. Put titles about the same " +
                "story or theme together. Leave out deals and promotions unless they are major news. For each " +
                "topic write a short title and a summary of one or two sentences based only on the titles."
        )
        appendLine(
            "Answer with JSON only: {\"topics\":[{\"title\":\"...\",\"summary\":\"...\",\"articles\":[1,4]}]}. " +
                "Write titles and summaries in ${language()}."
        )
        appendLine("Titles:")
        numberedTitles.forEach(::appendLine)
    }

    internal fun parseMuteRules(raw: String): List<SuggestedMuteRule> =
        listField(raw, "rules").mapNotNull { rule ->
            val name = (rule["name"] as? String)?.trim().orEmpty()
            val keywords = (rule["keywords"] as? List<*>).orEmpty().mapNotNull { (it as? String)?.trim() }
            if (name.isEmpty() || keywords.isEmpty()) return@mapNotNull null
            SuggestedMuteRule(name, keywords, (rule["reason"] as? String)?.trim().orEmpty())
        }

    internal fun parseTopics(raw: String): List<DigestTopicDraft> =
        listField(raw, "topics").mapNotNull { topic ->
            val title = (topic["title"] as? String)?.trim().orEmpty()
            val numbers = (topic["articles"] as? List<*>).orEmpty().mapNotNull(::articleNumber)
            if (title.isEmpty() || numbers.isEmpty()) return@mapNotNull null
            DigestTopicDraft(title, (topic["summary"] as? String)?.trim().orEmpty(), numbers)
        }

    private fun listField(raw: String, field: String): List<Map<*, *>> {
        val list = jsonObjectCandidates(raw, MAX_JSON_CANDIDATES).firstNotNullOfOrNull { candidate ->
            runCatching { mapAdapter.fromJson(candidate) }.getOrNull()?.get(field) as? List<*>
        } ?: throw CurationParseException("The model answer has no \"$field\" list.")
        return list.filterIsInstance<Map<*, *>>()
    }

    private fun articleNumber(value: Any?): Int? = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().trimStart('#').toIntOrNull()
        else -> null
    }
}
