package com.hiosdra.hreader.core.application.briefing

import com.hiosdra.hreader.core.application.port.out.SpokenSection
import java.text.BreakIterator
import java.util.Locale

private const val SPOKEN_BODY_LENGTH = 320
private const val SENTENCE_ENDINGS = ".!?。！？"
private const val CLOSING_MARKS = "\"'”’»)"
private val whitespace = "\\s+".toRegex()

internal fun spokenStory(pick: Pick, summary: String?, summaryLanguage: String): SpokenSection {
    val source = pick.lead.source.asSentence()
    if (!summary.isNullOrBlank()) return SpokenSection("$source ${summary.flat()}".trim(), summaryLanguage)
    val title = pick.lead.title.asSentence()
    val body = completeSentences(pick.lead.preview.flat().removePrefix(pick.lead.title.flat()).trim())
    return SpokenSection(listOf(source, title, body).filter(String::isNotBlank).joinToString(" "))
}

internal fun completeSentences(text: String): String {
    val boundaries = BreakIterator.getSentenceInstance(Locale.ROOT).apply { setText(text) }
    val spoken = StringBuilder()
    var start = boundaries.first()
    var end = boundaries.next()
    while (end != BreakIterator.DONE) {
        val sentence = text.substring(start, end).trim()
        if (!sentence.isComplete()) break
        if (spoken.isNotEmpty() && spoken.length + sentence.length > SPOKEN_BODY_LENGTH) break
        if (spoken.isNotEmpty()) spoken.append(' ')
        spoken.append(sentence)
        start = end
        end = boundaries.next()
    }
    return spoken.toString()
}

private fun String.isComplete(): Boolean {
    if (endsWith("…") || endsWith("...")) return false
    return trimEnd { it in CLOSING_MARKS }.lastOrNull()?.let { it in SENTENCE_ENDINGS } == true
}

private fun String.flat() = replace(whitespace, " ").trim()

private fun String.asSentence(): String {
    val text = flat()
    return if (text.isEmpty() || text.trimEnd { it in CLOSING_MARKS }.lastOrNull()?.let { it in SENTENCE_ENDINGS } == true) text
    else "$text."
}
