package com.hiosdra.hreader.core.application.content

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.security.MessageDigest

const val FEED_BOILERPLATE_SAMPLE_SIZE = 30
private const val MIN_ARTICLES_TO_LEARN = 5
private const val MIN_SHARE_OF_ARTICLES = 0.6
private const val FINGERPRINT_HEX_LENGTH = 16
private const val FINGERPRINT_SEPARATOR = ","
private const val TEXT_BLOCK_SELECTOR =
    "p, li, h1, h2, h3, h4, h5, h6, blockquote, figcaption, dt, dd, td, th, div"
private val WHITESPACE = Regex("\\s+")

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
        .flatMap { body -> textBlocks(Jsoup.parse(body)).map(::blockFingerprint).toSet() }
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
    val isBoilerplate = blocks.map { blockFingerprint(it) in boilerplate.fingerprints }
    val leading = isBoilerplate.takeWhile { it }.size
    if (leading == blocks.size) return false
    val trailing = isBoilerplate.takeLastWhile { it }.size
    val removed = blocks.take(leading) + blocks.takeLast(trailing)
    if (removed.isEmpty()) return false
    removed.forEach(Element::remove)
    return true
}

internal fun textBlocks(document: Document): List<Element> = document.body()
    .select(TEXT_BLOCK_SELECTOR)
    .filter { block -> block.select(TEXT_BLOCK_SELECTOR).size == 1 && normalizedBlockText(block).isNotEmpty() }

private fun blockFingerprint(block: Element): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(normalizedBlockText(block).toByteArray())
    return digest.joinToString("") { "%02x".format(it) }.take(FINGERPRINT_HEX_LENGTH)
}

private fun normalizedBlockText(block: Element): String =
    block.text().replace(' ', ' ').replace(WHITESPACE, " ").trim().lowercase()
