package com.hiosdra.hreader.core.application.content

import org.jsoup.parser.Parser
import java.util.Locale
import kotlin.math.ceil

private const val WORDS_PER_MINUTE = 250
private const val CHARACTERS_PER_MINUTE = 500
private const val SHORTEST_CREDIBLE_FEED_MINUTES = 2

private val RAWTEXT_IGNORED_TAGS = setOf("script", "style")
private val BLOCK_SEPARATOR_TAGS = setOf(
    "address", "article", "aside", "blockquote", "br", "dd", "div", "dl", "dt",
    "figcaption", "figure", "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header",
    "hr", "li", "main", "nav", "ol", "p", "pre", "section", "table", "td", "th", "tr", "ul"
)

fun readingMinutes(html: String): Int? {
    if (html.isBlank()) return null
    val plainText = extractPlainTextForReadingTime(html)
    var words = 0
    var cjkCharacters = 0
    var inWord = false
    var index = 0
    val length = plainText.length
    while (index < length) {
        val codePoint = plainText.codePointAt(index)
        val charCount = Character.charCount(codePoint)
        if (isUnspacedScript(codePoint)) {
            cjkCharacters++
            inWord = false
        } else if (Character.isLetterOrDigit(codePoint)) {
            if (!inWord) {
                words++
                inWord = true
            }
        } else if (inWord && isWordJoiner(codePoint)) {
            val nextIndex = index + charCount
            if (nextIndex >= length || !isWordPart(plainText.codePointAt(nextIndex))) {
                inWord = false
            }
        } else {
            inWord = false
        }
        index += charCount
    }
    if (words + cjkCharacters == 0) return null
    val minutes = words.toDouble() / WORDS_PER_MINUTE + cjkCharacters.toDouble() / CHARACTERS_PER_MINUTE
    return ceil(minutes).toInt()
}

fun credibleFeedMinutes(minutes: Int?): Int? = minutes?.takeIf { it >= SHORTEST_CREDIBLE_FEED_MINUTES }

private fun isUnspacedScript(codePoint: Int): Boolean = when (Character.UnicodeScript.of(codePoint)) {
    Character.UnicodeScript.HAN,
    Character.UnicodeScript.HIRAGANA,
    Character.UnicodeScript.KATAKANA -> true
    else -> false
}

private fun isWordPart(codePoint: Int): Boolean =
    !isUnspacedScript(codePoint) && Character.isLetterOrDigit(codePoint)

private fun isWordJoiner(codePoint: Int): Boolean =
    codePoint == '\''.code || codePoint == '’'.code || codePoint == '-'.code

private fun extractPlainTextForReadingTime(html: String): String {
    val output = StringBuilder(html.length / 2)
    val length = html.length
    var index = 0
    while (index < length) {
        if (startsHtmlMarkup(html, index)) {
            if (html.startsWith("<!--", index)) {
                val endComment = html.indexOf("-->", index + 4)
                index = if (endComment < 0) length else endComment + 3
                continue
            }
            val marker = html[index + 1]
            if (marker == '!' || marker == '?') {
                val endDecl = html.indexOf('>', index + 2)
                index = if (endDecl < 0) length else endDecl + 1
                continue
            }
            val tagEnd = findTagEnd(html, index + 1)
            val parsed = parseTagHeader(html, index + 1, tagEnd)
            val afterTag = if (tagEnd < length) tagEnd + 1 else length
            if (parsed != null) {
                if (!parsed.isClosing && !parsed.isSelfClosing && parsed.name in RAWTEXT_IGNORED_TAGS) {
                    index = findRawTextClosingTagEnd(html, afterTag, parsed.name)
                    continue
                }
                if (parsed.name in BLOCK_SEPARATOR_TAGS) {
                    output.append(' ')
                }
            }
            index = afterTag
            continue
        }
        val nextMarkup = nextMarkupStart(html, index + 1)
        val segment = html.substring(index, nextMarkup)
        if (segment.indexOf('&') >= 0) {
            output.append(Parser.unescapeEntities(segment, false))
        } else {
            output.append(segment)
        }
        index = nextMarkup
    }
    return output.toString()
}

internal data class HtmlTagHeader(
    val name: String,
    val isClosing: Boolean,
    val isSelfClosing: Boolean
)

internal fun startsHtmlMarkup(html: String, index: Int): Boolean {
    if (index >= html.length || html[index] != '<' || index + 1 >= html.length) return false
    val next = html[index + 1]
    return (next in 'a'..'z') || (next in 'A'..'Z') || next == '/' || next == '!' || next == '?'
}

internal fun nextMarkupStart(html: String, fromIndex: Int): Int {
    val length = html.length
    var cursor = fromIndex
    while (cursor < length) {
        val lt = html.indexOf('<', cursor)
        if (lt < 0) return length
        if (startsHtmlMarkup(html, lt)) return lt
        cursor = lt + 1
    }
    return length
}

internal fun findRawTextClosingTagEnd(html: String, start: Int, tagName: String): Int {
    val length = html.length
    val nameLen = tagName.length
    var cursor = start
    while (cursor < length) {
        val lt = html.indexOf('<', cursor)
        if (lt < 0) return length
        if (lt + 2 + nameLen <= length &&
            html[lt + 1] == '/' &&
            html.regionMatches(lt + 2, tagName, 0, nameLen, ignoreCase = true)
        ) {
            val afterName = lt + 2 + nameLen
            val validBoundary = afterName == length ||
                html[afterName] == '>' ||
                html[afterName] == '/' ||
                html[afterName].isWhitespace()
            if (validBoundary) {
                val closeEnd = html.indexOf('>', afterName)
                return if (closeEnd < 0) length else closeEnd + 1
            }
        }
        cursor = lt + 1
    }
    return length
}

internal fun findTagEnd(html: String, start: Int): Int {
    var index = start
    val length = html.length
    var quote = '\u0000'
    while (index < length) {
        val ch = html[index]
        if (quote != '\u0000') {
            if (ch == quote) quote = '\u0000'
        } else if (ch == '"' || ch == '\'') {
            quote = ch
        } else if (ch == '>') {
            return index
        }
        index++
    }
    return length
}

internal fun parseTagHeader(html: String, start: Int, end: Int): HtmlTagHeader? {
    var index = start
    while (index < end && html[index].isWhitespace()) index++
    if (index >= end) return null
    val isClosing = html[index] == '/'
    if (isClosing) {
        index++
        while (index < end && html[index].isWhitespace()) index++
    }
    val nameStart = index
    while (index < end) {
        val ch = html[index]
        if (ch.isLetterOrDigit() || ch == '-' || ch == ':' || ch == '_') index++ else break
    }
    if (index == nameStart) return null
    val name = html.substring(nameStart, index).lowercase(Locale.ROOT)
    var tail = end - 1
    while (tail >= index && html[tail].isWhitespace()) tail--
    val isSelfClosing = !isClosing && tail >= index && html[tail] == '/'
    return HtmlTagHeader(name = name, isClosing = isClosing, isSelfClosing = isSelfClosing)
}
