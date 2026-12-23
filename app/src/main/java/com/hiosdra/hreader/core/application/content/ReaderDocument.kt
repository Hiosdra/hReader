package com.hiosdra.hreader.core.application.content

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

internal const val INLINE_IMAGE_CLASS = "hreader-inline"

private const val MAX_INLINE_IMAGE_SIZE = 40
private const val CONTROL_SELECTOR = "button, input, select, textarea"
private const val DECORATION_SELECTOR = "svg[aria-hidden=true], a svg, ins.adsbygoogle"
private const val MEDIA_SELECTOR = "img, picture, svg, canvas, hr, table"
private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6", "dt")
private val ICON_CLASSES = setOf("emoji", "wp-smiley", "twemoji", "smiley", "emoticon")
private val ICON_PATHS = listOf("/emoji/", "/twemoji/", "/smilies/", "/smileys/")

internal fun prepareReaderDocument(document: Document) {
    removePageControls(document)
    removePageDecorations(document)
    document.select("img").filter(Element::belongsInText).forEach { it.addClass(INLINE_IMAGE_CLASS) }
}

private fun removePageControls(document: Document) {
    document.select(CONTROL_SELECTOR).toList().forEach { control ->
        val parent = control.parent()
        if (control.wrapsContent()) control.unwrap() else control.remove()
        parent?.removeWhileEmpty()
    }
}

private fun removePageDecorations(document: Document) {
    document.select(DECORATION_SELECTOR).toList().forEach { decoration ->
        val parent = decoration.parent()
        decoration.remove()
        parent?.removeWhileEmpty()
    }
}

private fun Element.wrapsContent(): Boolean =
    selectFirst("img, picture") != null ||
        hasAttr("aria-expanded") && hasText() && parents().any { it.normalName() in HEADING_TAGS }

private fun Element.removeWhileEmpty() {
    var candidate: Element? = this
    while (candidate != null && candidate.normalName() !in setOf("body", "html") && candidate.isBlankContainer()) {
        val parent = candidate.parent()
        candidate.remove()
        candidate = parent
    }
}

private fun Element.isBlankContainer(): Boolean =
    !hasText() && selectFirst(MEDIA_SELECTOR) == null

private fun Element.belongsInText(): Boolean {
    if (parents().any { it.normalName() == "figure" }) return false
    return hasIconMarkup() || (isDeclaredSmall() && sharesLineWithText())
}

private fun Element.hasIconMarkup(): Boolean =
    classNames().any { it.lowercase() in ICON_CLASSES } ||
        ICON_PATHS.any { attr("src").contains(it, ignoreCase = true) }

private fun Element.isDeclaredSmall(): Boolean {
    val sizes = listOf("width", "height").mapNotNull { attr(it).removeSuffix("px").trim().toIntOrNull() }
    return sizes.isNotEmpty() && sizes.all { it in 1..MAX_INLINE_IMAGE_SIZE }
}

private fun Element.sharesLineWithText(): Boolean {
    val line = parents().firstOrNull(Element::isBlock) ?: return false
    return line.hasText()
}
