package com.hiosdra.hreader.core.application.content

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

private const val PREVIEW_MAX_LENGTH = 400

private val COLLAPSIBLE_WHITESPACE = Regex("\\s+")

fun extractArticlePreview(html: String?, boilerplate: FeedBoilerplate = FeedBoilerplate.NONE): String? {
    if (html.isNullOrBlank()) return null
    val text = plainText(html, boilerplate)
    if (!text.isReadableText()) return null
    return text.take(PREVIEW_MAX_LENGTH)
}

fun hasReadableArticleText(html: String?): Boolean {
    if (html.isNullOrBlank()) return false
    val document = runCatching { Jsoup.parse(html) }.getOrNull() ?: return false
    document.removeNonReadableElements()
    return document.text().replace("\n", " ").isReadableText()
}

fun articleWordCount(html: String?): Int? {
    if (html.isNullOrBlank()) return null
    val text = plainText(html)
    if (!text.isReadableText()) return null
    return text.split(COLLAPSIBLE_WHITESPACE).count { word -> word.any(Char::isLetterOrDigit) }
}

fun articlePreviewHtml(preview: String?): String? {
    if (preview.isNullOrBlank()) return null
    val escaped = Jsoup.parseBodyFragment("").body().appendText(preview).html()
    return "<p>$escaped</p>"
}

private fun plainText(html: String, boilerplate: FeedBoilerplate = FeedBoilerplate.NONE): String {
    val document = runCatching { Jsoup.parse(html) }.getOrNull() ?: return ""
    stripFeedBoilerplate(document, boilerplate)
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

private fun String.isReadableText(): Boolean = replace('\u00A0', ' ').isNotBlank()

private fun Document.readableText(): String {
    select("br, p, div, li, h1, h2, h3, h4, h5, h6, tr, blockquote").forEach { it.appendText(" ") }
    val raw = text().replace("\n", " ")
    return if (raw.contains("  ") || raw.any { it in '\t'..'\r' }) {
        raw.replace(COLLAPSIBLE_WHITESPACE, " ").trim()
    } else {
        raw.trim()
    }
}
