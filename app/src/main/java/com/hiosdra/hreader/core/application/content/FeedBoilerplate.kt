package com.hiosdra.hreader.core.application.content

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.select.NodeVisitor
import java.security.MessageDigest

const val FEED_BOILERPLATE_SAMPLE_SIZE = 30
private const val MIN_ARTICLES_TO_LEARN = 5
private const val MIN_SHARE_OF_ARTICLES = 0.6
private const val FINGERPRINT_HEX_LENGTH = 16
private const val FINGERPRINT_SEPARATOR = ","
private val TEXT_BLOCK_TAGS = setOf(
    "p", "li", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "figcaption", "dt", "dd", "td", "th", "div"
)
private val WHITESPACE = Regex("\\s+")
private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
private val CREDIT_LINE = Regex("(?:image |photo )?credits?: .{1,80}")
private const val BYLINE_MAX_WORDS = 6

data class FeedBoilerplate(val fingerprints: Set<String>) {
    val isEmpty: Boolean
        get() = fingerprints.isEmpty()

    fun encode(): String = fingerprints.sorted().joinToString(FINGERPRINT_SEPARATOR)

    companion object {
        val NONE = FeedBoilerplate(emptySet())

        fun decode(encoded: String?): FeedBoilerplate = encoded
            ?.split(FINGERPRINT_SEPARATOR)
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?.let(::FeedBoilerplate)
            ?: NONE
    }
}

fun learnFeedBoilerplate(articleBodies: List<String>): FeedBoilerplate {
    val documents = articleBodies.filter { it.isNotBlank() }
    if (documents.size < MIN_ARTICLES_TO_LEARN) return FeedBoilerplate.NONE
    val articlesPerFingerprint = documents
        .flatMap { body -> textBlocks(Jsoup.parse(body)).mapNotNull(::blockFingerprint).toSet() }
        .groupingBy { it }
        .eachCount()
    val threshold = documents.size * MIN_SHARE_OF_ARTICLES
    return FeedBoilerplate(articlesPerFingerprint.filterValues { it >= threshold }.keys)
}

fun stripFeedBoilerplate(html: String, boilerplate: FeedBoilerplate): String {
    if (boilerplate.isEmpty || html.isBlank()) return html
    val document = Jsoup.parseBodyFragment(html)
    if (!stripFeedBoilerplate(document, boilerplate)) return html
    return document.body().html()
}

fun stripFeedBoilerplate(document: Document, boilerplate: FeedBoilerplate): Boolean {
    if (boilerplate.isEmpty) return false
    val blocks = textBlocks(document)
    val removed = mutableListOf<Element>()
    var firstContent = 0
    while (firstContent < blocks.size) {
        val block = blocks[firstContent]
        val fingerprint = blockFingerprint(block)
        if (fingerprint != null && fingerprint !in boilerplate.fingerprints) break
        if (fingerprint != null) removed.add(block)
        firstContent++
    }
    if (firstContent == blocks.size) return false
    for (index in blocks.lastIndex downTo firstContent + 1) {
        val block = blocks[index]
        val fingerprint = blockFingerprint(block) ?: continue
        if (fingerprint !in boilerplate.fingerprints) break
        removed.add(block)
    }
    removed.forEach(Element::remove)
    return removed.isNotEmpty()
}

internal fun stripPreviewClutter(document: Document, boilerplate: FeedBoilerplate) {
    val hasFingerprints = !boilerplate.isEmpty
    val blocks = textBlocks(document).mapNotNull { block ->
        val text = normalizedBlockText(block)
        if (text.isEmpty()) {
            null
        } else {
            PreviewBlock(
                element = block,
                text = text,
                fingerprint = if (hasFingerprints) sha256Prefix(text) else null
            )
        }
    }
    if (blocks.isEmpty()) return
    val clutter = blocks.filterTo(mutableListOf()) { block ->
        (block.fingerprint != null && block.fingerprint in boilerplate.fingerprints) ||
            CREDIT_LINE.matches(block.text)
    }
    if (clutter.size == blocks.size) return
    val first = blocks.first()
    val learnedFollows = hasFingerprints && blocks.getOrNull(1)?.fingerprint in boilerplate.fingerprints
    if (learnedFollows && first !in clutter && first.element.isByline(first.text)) clutter.add(first)
    if (clutter.size < blocks.size) clutter.forEach { it.element.remove() }
}

private data class PreviewBlock(
    val element: Element,
    val text: String,
    val fingerprint: String?
)

private fun Element.isByline(normalizedText: String): Boolean {
    if (normalName() in HEADING_TAGS) return false
    return normalizedText.split(' ').size <= BYLINE_MAX_WORDS && normalizedText.last().isLetterOrDigit()
}

private fun textBlocks(document: Document): List<Element> {
    val blocks = mutableListOf<Element>()
    document.body().traverse(object : NodeVisitor {
        private var leaf: Element? = null

        override fun head(node: Node, depth: Int) {
            if (node is Element && node.normalName() in TEXT_BLOCK_TAGS) leaf = node
        }

        override fun tail(node: Node, depth: Int) {
            if (node === leaf) {
                blocks.add(node)
                leaf = null
            }
        }
    })
    return blocks
}

private val SHA256_DIGEST = ThreadLocal.withInitial { MessageDigest.getInstance("SHA-256") }

private fun blockFingerprint(block: Element): String? {
    val text = normalizedBlockText(block)
    if (text.isEmpty()) return null
    return sha256Prefix(text)
}

private fun sha256Prefix(text: String): String {
    val digest = checkNotNull(SHA256_DIGEST.get())
    digest.reset()
    return digest.digest(text.toByteArray()).toHexString(0, FINGERPRINT_HEX_LENGTH / 2)
}

private fun normalizedBlockText(block: Element): String =
    block.text().replace(' ', ' ').replace(WHITESPACE, " ").trim().lowercase()
