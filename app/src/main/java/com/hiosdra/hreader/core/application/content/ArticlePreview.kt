package com.hiosdra.hreader.core.application.content

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

private const val PREVIEW_MAX_LENGTH = 400

private val COLLAPSIBLE_WHITESPACE = Regex("\\s+")
private val NON_READABLE_CONTAINER_TAGS = setOf(
    "script", "style", "nav", "footer", "aside", "noscript", "svg", "figure", "figcaption", "video", "audio"
)

fun extractArticlePreview(html: String?, boilerplate: FeedBoilerplate = FeedBoilerplate.NONE): String? {
    if (html.isNullOrBlank()) return null
    val text = plainText(html, boilerplate)
    if (!text.isReadableText()) return null
    return text.take(PREVIEW_MAX_LENGTH)
}

fun hasReadableArticleText(html: String?): Boolean {
    if (html.isNullOrBlank()) return false
    val length = html.length
    var index = 0
    val skippedStack = ArrayDeque<String>()
    while (index < length) {
        val ch = html[index]
        if (ch == '<') {
            if (html.startsWith("<!--", index)) {
                val endComment = html.indexOf("-->", index + 4)
                index = if (endComment < 0) length else endComment + 3
                continue
            }
            val tagEnd = findTagEnd(html, index + 1)
            val parsed = parseTagHeader(html, index + 1, tagEnd)
            if (parsed != null && parsed.name in NON_READABLE_CONTAINER_TAGS) {
                if (parsed.isClosing) {
                    val matchIndex = skippedStack.lastIndexOf(parsed.name)
                    if (matchIndex >= 0) {
                        while (skippedStack.size > matchIndex) skippedStack.removeLast()
                    }
                } else if (!parsed.isSelfClosing) {
                    skippedStack.addLast(parsed.name)
                }
            }
            index = if (tagEnd < length) tagEnd + 1 else length
            continue
        }
        val nextTag = html.indexOf('<', index).let { if (it < 0) length else it }
        if (skippedStack.isEmpty()) {
            val segment = html.substring(index, nextTag)
            val text = if (segment.indexOf('&') >= 0) {
                Parser.unescapeEntities(segment, false)
            } else {
                segment
            }
            if (text.isReadableText()) return true
        }
        index = nextTag
    }
    return false
}

fun articleWordCount(html: String?): Int? {
    if (html.isNullOrBlank()) return null
    val text = plainText(html)
    if (!text.isReadableText()) return null
    return text.split(COLLAPSIBLE_WHITESPACE).count { word -> word.any(Char::isLetterOrDigit) }
}

fun articlePreviewHtml(preview: String?): String? {
    if (preview.isNullOrBlank()) return null
    val escaped = buildString(preview.length + 16) {
        append("<p>")
        for (ch in preview) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                else -> append(ch)
            }
        }
        append("</p>")
    }
    return escaped
}

private fun plainText(html: String, boilerplate: FeedBoilerplate = FeedBoilerplate.NONE): String {
    val document = runCatching { Jsoup.parse(html) }.getOrNull() ?: return ""
    stripPreviewClutter(document, boilerplate)
    document.removeNonReadableElements()
    separateAdjacentInlineElements(document)
    return document.readableText()
}

private fun Document.removeNonReadableElements() {
    select(
        "script, style, nav, footer, aside, noscript, svg, figure, figcaption, video, audio, source, picture, img"
    )
        .remove()
}

private fun separateAdjacentInlineElements(document: Document) {
    document.body().select("*").forEach { element ->
        val next = element.nextSibling() as? Element ?: return@forEach
        if (element.isBlock || next.isBlock || element.tagName() == "br") return@forEach
        element.after(TextNode(" "))
    }
}

private fun String.isReadableText(): Boolean {
    for (i in indices) {
        val ch = this[i]
        if (!ch.isWhitespace() && ch != '\u00A0') return true
    }
    return false
}

private fun Document.readableText(): String {
    select("br, p, div, li, h1, h2, h3, h4, h5, h6, tr, blockquote").forEach { it.appendText(" ") }
    val raw = text().replace("\n", " ")
    return if (raw.contains("  ") || raw.any { it in '\t'..'\r' }) {
        raw.replace(COLLAPSIBLE_WHITESPACE, " ").trim()
    } else {
        raw.trim()
    }
}
