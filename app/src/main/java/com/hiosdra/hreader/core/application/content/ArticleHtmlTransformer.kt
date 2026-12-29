package com.hiosdra.hreader.core.application.content

import org.jsoup.Jsoup

private const val MAX_CACHED_ARTICLE_CHARACTERS = 2_000_000L

object ArticleHtmlTransformer {
    private val cache = WeightedStringLruCache<CacheKey>(MAX_CACHED_ARTICLE_CHARACTERS)

    fun transform(
        html: String,
        baseUrl: String?,
        articleTitle: String,
        embeddedMediaLabel: String,
        boilerplate: FeedBoilerplate = FeedBoilerplate.NONE
    ): String {
        if (html.isBlank()) return html
        val key = CacheKey(
            contentFingerprint(html, baseUrl, articleTitle, embeddedMediaLabel),
            boilerplate.encode()
        )
        cache[key]?.let { return it }
        val document = Jsoup.parse(html, baseUrl.orEmpty())
        sanitizeArticleDocument(document, embeddedMediaLabel)
        prepareReaderDocument(document)
        removeDuplicateArticleTitle(document, articleTitle)
        stripFeedBoilerplate(document, boilerplate)
        val transformed = document.body().html()
        cache.put(key, transformed)
        return transformed
    }

    private data class CacheKey(val fingerprint: String, val boilerplate: String)
}
