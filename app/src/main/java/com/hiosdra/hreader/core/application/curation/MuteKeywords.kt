package com.hiosdra.hreader.core.application.curation

private const val MAX_KEYWORDS_PER_RULE = 6
private const val MAX_KEYWORD_LENGTH = 40
private const val WORD_CHARACTER = "[\\p{L}\\p{N}]"

fun normalizeMuteKeywords(keywords: List<String>): List<String> = keywords
    .map { it.trim().lowercase() }
    .filter { it.isNotEmpty() && it.length <= MAX_KEYWORD_LENGTH }
    .distinct()
    .take(MAX_KEYWORDS_PER_RULE)

fun titleMatchesMuteKeywords(title: String, keywords: List<String>): Boolean {
    val normalizedTitle = title.lowercase()
    return keywords.any { keyword -> keywordPattern(keyword).containsMatchIn(normalizedTitle) }
}

fun List<MuteRule>.mutes(feedUrl: String, title: String): Boolean =
    any { rule -> rule.feedUrl == feedUrl && titleMatchesMuteKeywords(title, rule.keywords) }

fun muteRuleKey(feedUrl: String, keywords: List<String>): String =
    feedUrl + "|" + normalizeMuteKeywords(keywords).sorted().joinToString(",")

private fun keywordPattern(keyword: String): Regex {
    val start = if (keyword.first().isLetterOrDigit()) "(?<!$WORD_CHARACTER)" else ""
    val end = if (keyword.last().isLetterOrDigit()) "(?!$WORD_CHARACTER)" else ""
    return Regex(start + Regex.escape(keyword) + end)
}
