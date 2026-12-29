package com.hiosdra.hreader.core.application.content

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticlePreviewTest {

    @Test
    fun `takes the readable text out of the markup`() {
        val preview = extractArticlePreview("<p>Hello <strong>world</strong>.</p>")

        assertEquals("Hello world.", preview)
    }

    @Test
    fun `separates block elements instead of running them together`() {
        val preview = extractArticlePreview("<h1>Headline</h1><p>Body text</p>")

        assertEquals("Headline Body text", preview)
    }

    @Test
    fun `drops scripts styles and media`() {
        val html = """
            <style>.a{color:red}</style>
            <script>alert('x')</script>
            <figure><img src="x.png"><figcaption>Caption</figcaption></figure>
            <p>The actual article.</p>
        """.trimIndent()

        assertEquals("The actual article.", extractArticlePreview(html))
    }

    @Test
    fun `returns null for nothing worth showing`() {
        assertNull(extractArticlePreview(null))
        assertNull(extractArticlePreview(""))
        assertNull(extractArticlePreview("<img src=\"only-an-image.png\">"))
    }

    @Test
    fun `detects whether markup contains readable article text`() {
        assertTrue(hasReadableArticleText("<p>Article text.</p>"))
        assertTrue(hasReadableArticleText("<p>  Article text.  </p>"))
        assertFalse(hasReadableArticleText(null))
        assertFalse(hasReadableArticleText(" \n\t"))
        assertFalse(hasReadableArticleText("<p> </p><img src=\"only-an-image.png\">"))
        assertFalse(hasReadableArticleText("<nav>Menu</nav><footer>Footer</footer>"))
        assertFalse(hasReadableArticleText("&nbsp;"))
        assertFalse(hasReadableArticleText("<!-- hidden --><figure><figcaption>Only caption</figcaption></figure>"))
        assertTrue(hasReadableArticleText("<nav>Menu</nav><p>Visible &amp; readable</p>"))
    }

    @Test
    fun `collapses runs of whitespace`() {
        val preview = extractArticlePreview("<p>Too    many\n\n spaces</p>")

        assertEquals("Too many spaces", preview)
    }

    @Test
    fun `stays bounded for a long article`() {
        val preview = extractArticlePreview("<p>${"word ".repeat(1000)}</p>")

        assertTrue((preview?.length ?: 0) <= 400)
    }

    @Test
    fun `turns a preview into escaped article html`() {
        assertEquals(
            "<p>2 &lt; 3 &amp; 4</p>",
            articlePreviewHtml("2 < 3 & 4")
        )
    }

    @Test
    fun `returns no html for an empty preview`() {
        assertNull(articlePreviewHtml("  "))
    }

    @Test
    fun `hasReadableArticleText matches Jsoup across varied HTML edge cases`() {
        val samples = listOf(
            "a < b",
            "<p>a < b</p>",
            "I <3 it's great",
            "<p>I <3 it's</p>",
            "<p>x <= 5</p>",
            "<!-- <p>hidden</p> -->",
            "<!-- unclosed comment text",
            "<p>hello <b>world",
            "<p><span attr=\"unclosed",
            "<a title=\"a > b\" data-x='c > d'>link</a>",
            "<a title=\"a > b\"></a>",
            "<script>// don't\nif (a < b) { console.log('hi'); }</script>",
            "<script>if (a < b) {}</script><p>Real</p>",
            "<style>div > p { content: 'hi'; }</style>",
            "<nav><div><a href=\"/\">Home</a></div></nav><footer>Foot</footer>",
            "<figure><img src=\"x.png\"><figcaption>Caption</figcaption></figure>",
            "<noscript>Fallback text</noscript>",
            "<svg><title>Icon</title></svg>",
            "&nbsp;&#160; \t\n",
            "&lt;b&gt;",
            "<!DOCTYPE html><?xml version=\"1.0\"?><p>Body</p>",
            "<img src=\"only.png\"><video><source src=\"a.mp4\"></video>"
        )

        samples.forEach { html ->
            assertEquals("Mismatch for: $html", jsoupHasReadableArticleText(html), hasReadableArticleText(html))
        }
    }

    private fun jsoupHasReadableArticleText(html: String): Boolean {
        val document = Jsoup.parse(html)
        document.select(
            "script, style, nav, footer, aside, noscript, svg, figure, figcaption, video, audio, source, picture, img"
        ).remove()
        return document.text().replace("\n", " ").replace('\u00A0', ' ').isNotBlank()
    }
}
