package com.hiosdra.hreader.adapter.ai.gemma

import android.util.Log
import com.hiosdra.hreader.adapter.ai.common.jsonObjectCandidates
import com.hiosdra.hreader.adapter.ai.common.nestedJsonObjects
import com.hiosdra.hreader.core.application.curation.SuggestedMuteRule
import com.hiosdra.hreader.core.application.curation.TitleForSuggestion
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.Locale

private const val MAX_JSON_CANDIDATES = 3
private const val MUTE_RULES_MAX_OUTPUT_TOKENS = 500
private const val NOISE_MAX_OUTPUT_TOKENS = 200
private const val CURATION_TEMPERATURE = 0.2
private const val OPENED_MARKER = "[OPENED] "
private const val CURATION_TAG = "GemmaCuration"

private const val SYSTEM_PROMPT =
    "You help one person keep up with their RSS feeds without reading everything. " +
        "You answer with a single JSON object and nothing else."

class CurationParseException(message: String) : Exception(message)

class GemmaCurationAssistant(
    private val engine: GemmaInferenceEngine,
    moshi: Moshi,
    private val language: () -> String = { Locale.getDefault().getDisplayLanguage(Locale.ENGLISH) },
    private val logWarning: (String) -> Unit = { Log.w(CURATION_TAG, it) }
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

    override suspend fun findNoise(
        feedTitle: String,
        numberedArticles: List<String>,
        keptTitles: List<String>
    ): Result<Set<Int>> =
        engine.generate(
            systemPrompt = SYSTEM_PROMPT,
            userPrompt = noisePrompt(feedTitle, numberedArticles, keptTitles),
            maxOutputTokens = NOISE_MAX_OUTPUT_TOKENS,
            temperature = CURATION_TEMPERATURE
        ).mapCatching(::parseNoise)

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

    internal fun noisePrompt(
        feedTitle: String,
        numberedArticles: List<String>,
        keptTitles: List<String> = emptyList()
    ): String = buildString {
        appendLine("Feed: $feedTitle")
        appendLine("Below are numbered unread articles from this feed, each a title and the start of its text.")
        appendLine(
            "Pick the ones that are noise: deals and discounts, sponsored or promotional posts, giveaways, " +
                "clickbait, thin listicles, minor rumours and repeated announcements. Everything else, such as " +
                "news, analysis, reviews and guides, is valuable and must not be picked. When unsure, do not pick."
        )
        if (keptTitles.isNotEmpty()) {
            appendLine("The person rescued these earlier picks from this feed, so similar articles are not noise:")
            keptTitles.forEach { appendLine("- $it") }
        }
        appendLine("Answer with JSON only: {\"noise\":[2,5]}. Use an empty list when nothing is noise.")
        appendLine("Articles:")
        numberedArticles.forEach(::appendLine)
    }

    internal fun parseMuteRules(raw: String): List<SuggestedMuteRule> =
        items(raw, "rules", identifyingKeys = RULE_NAME_KEYS).mapNotNull { rule ->
            val name = rule.text(RULE_NAME_KEYS)
            val keywords = rule.list(KEYWORD_KEYS).mapNotNull { (it as? String)?.trim() }.filter { it.isNotEmpty() }
            if (name.isEmpty() || keywords.isEmpty()) return@mapNotNull null
            SuggestedMuteRule(name, keywords, rule.text(REASON_KEYS))
        }.also { if (it.isEmpty()) logUnusable("mute rules", raw) }

    internal fun parseNoise(raw: String): Set<Int> {
        val noise = jsonObjectCandidates(raw, MAX_JSON_CANDIDATES).firstNotNullOfOrNull { candidate ->
            val root = parse(candidate)?.lowercaseKeys() ?: return@firstNotNullOfOrNull null
            if (NOISE_KEYS.none(root::containsKey)) null else root.list(NOISE_KEYS)
        }
        if (noise == null) {
            logUnusable("noise", raw)
            throw CurationParseException("The model answer has no \"noise\" list.")
        }
        return noise.flatMap(::articleNumbers).toSet()
    }

    private fun items(raw: String, field: String, identifyingKeys: List<String>): List<Map<*, *>> {
        val complete = jsonObjectCandidates(raw, MAX_JSON_CANDIDATES).firstNotNullOfOrNull { candidate ->
            parse(candidate)?.let { root -> root.lowercaseKeys()[field] as? List<*> }
        }
        if (complete != null) return complete.filterIsInstance<Map<*, *>>().map { it.lowercaseKeys() }
        val salvaged = nestedJsonObjects(raw, MAX_SALVAGED_OBJECTS)
            .mapNotNull(::parse)
            .map { it.lowercaseKeys() }
            .filter { item -> identifyingKeys.any(item::containsKey) }
        if (salvaged.isEmpty()) {
            logUnusable(field, raw)
            throw CurationParseException("The model answer has no \"$field\" list.")
        }
        return salvaged
    }

    private fun parse(json: String): Map<String, Any?>? = runCatching { mapAdapter.fromJson(json) }.getOrNull()

    private fun Map<*, *>.lowercaseKeys(): Map<String, Any?> = entries.associate { (key, value) ->
        key.toString().trim().lowercase() to value
    }

    private fun Map<*, *>.text(keys: List<String>): String =
        keys.firstNotNullOfOrNull { (this[it] as? String)?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()

    private fun Map<*, *>.list(keys: List<String>): List<Any?> = keys.firstNotNullOfOrNull { key ->
        when (val value = this[key]) {
            is List<*> -> value
            is String, is Number -> listOf(value)
            else -> null
        }
    }.orEmpty()

    private fun articleNumbers(value: Any?): List<Int> = when (value) {
        is Number -> listOf(value.toInt())
        is String -> NUMBER.findAll(value).mapNotNull { it.value.toIntOrNull() }.toList()
        else -> emptyList()
    }

    private fun logUnusable(what: String, raw: String) {
        logWarning("Unusable $what from Gemma (${raw.length} chars): ${raw.take(LOGGED_ANSWER_CHARACTERS)}")
    }

    private companion object {
        const val MAX_SALVAGED_OBJECTS = 64
        const val LOGGED_ANSWER_CHARACTERS = 800
        val NUMBER = Regex("\\d+")
        val RULE_NAME_KEYS = listOf("name", "label", "title")
        val KEYWORD_KEYS = listOf("keywords", "phrases", "keyword")
        val REASON_KEYS = listOf("reason", "why", "description")
        val NOISE_KEYS = listOf("noise", "articles", "numbers", "ids", "items")
    }
}
