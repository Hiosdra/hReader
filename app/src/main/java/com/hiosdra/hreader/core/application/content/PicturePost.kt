package com.hiosdra.hreader.core.application.content

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

private const val MAX_PICTURE_POST_TEXT = 400
private const val MIN_PAGE_LINKS = 10
private const val MIN_PAGE_LINK_SHARE = 0.25
private const val MAX_PAGE_PROSE = 500
private const val MIN_PROSE_PARAGRAPH = 80
private const val MAX_PROSE_LINK_SHARE = 0.4
private const val MIN_CAPTION_WORDS = 3
private const val TRACKING_PIXEL_SIZE = 2
private val CAPTION_WHITESPACE = Regex("\\s+")

fun picturePostOrNull(feedHtml: String?): String? {
    if (feedHtml.isNullOrBlank() || !feedHtml.contains("<img", ignoreCase = true)) return null
    val document = Jsoup.parseBodyFragment(feedHtml)
    val pictures = document.select("img[src]").filterNot(Element::isTrackingPixel)
    if (pictures.isEmpty() || document.body().text().length > MAX_PICTURE_POST_TEXT) return null
    val captionsAdded = pictures.map { addMissingCaption(document, it) }.any { it }
    return if (captionsAdded) document.body().html() else feedHtml
}

internal fun couldBeMostlyPageNavigation(pageHtml: String): Boolean {
    var count = 0
    var index = 0
    val length = pageHtml.length
    while (index + 2 < length) {
        if (pageHtml[index] == '<' && (pageHtml[index + 1] == 'a' || pageHtml[index + 1] == 'A')) {
            val next = pageHtml[index + 2]
            if (next.isWhitespace() || next == '>' || next == '/') {
                count++
                if (count >= MIN_PAGE_LINKS) return true
            }
        }
        index++
    }
    return false
}

fun isMostlyPageNavigation(pageHtml: String): Boolean {
    if (!couldBeMostlyPageNavigation(pageHtml)) return false
    val body = Jsoup.parseBodyFragment(pageHtml).body()
    val links = body.select("a[href]")
    val textLength = body.text().length
    if (links.size < MIN_PAGE_LINKS || textLength == 0) return false
    val prose = proseLength(body)
    if (prose == 0) return true
    return prose <= MAX_PAGE_PROSE && linkTextLength(body).toDouble() / textLength >= MIN_PAGE_LINK_SHARE
}

private fun proseLength(body: Element): Int = body.allElements
    .filter { element -> element.ownText().isNotBlank() }
    .filterNot { it.normalName() == "a" }
    .sumOf { element ->
        val text = element.text().length
        val linkShare = if (text == 0) 1.0 else linkTextLength(element).toDouble() / text
        if (text >= MIN_PROSE_PARAGRAPH && linkShare <= MAX_PROSE_LINK_SHARE) element.ownText().length else 0
    }

private fun linkTextLength(element: Element): Int = element.select("a[href]").sumOf { it.text().length }

private fun Element.isTrackingPixel(): Boolean = listOf("width", "height").any { name ->
    attr(name).toIntOrNull()?.let { it <= TRACKING_PIXEL_SIZE } == true
}

private fun addMissingCaption(document: Document, picture: Element): Boolean {
    val caption = picture.attr("title").replace(CAPTION_WHITESPACE, " ").trim()
    if (caption.split(' ').size < MIN_CAPTION_WORDS) return false
    if (document.body().text().contains(caption, ignoreCase = true)) return false
    val anchor = picture.parent()?.takeIf { it.normalName() == "a" } ?: picture
    anchor.after(Element("p").text(caption))
    return true
}
