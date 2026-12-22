package com.hiosdra.hreader.core.application.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedBoilerplateTest {
    private val promotion =
        "<p><a href=\"https://google.com\">Add Example Tech on Google: <img src=\"badge.png\">Preferred Source</a>" +
            "<a href=\"https://discover.google.com\">Google Discover</a></p>"
    private val newsletter = "<p>Sign up for the Example Tech newsletter.</p>"

    @Test
    fun `nested blocks keep the article and ignore empty siblings when removing promotions`() {
        val boilerplate = learnFeedBoilerplate(articles(6))
        val html = "<div><div> </div>$promotion<p>Body</p>$newsletter<p>&nbsp;</p></div>"
        assertEquals("Body", extractArticlePreview(html, boilerplate))
    }

    @Test
    fun `blocks repeated in most articles of a feed are learned as boilerplate`() {
        val boilerplate = learnFeedBoilerplate(articles(6))

        assertEquals(2, boilerplate.fingerprints.size)
    }

    @Test
    fun `feeds with too few articles learn nothing`() {
        assertTrue(learnFeedBoilerplate(articles(4)).isEmpty)
    }

    @Test
    fun `blocks present in a minority of articles are not boilerplate`() {
        val bodies = articles(4) + List(4) { index -> "<p>Unique opening $index</p><p>Body $index</p>" }

        assertTrue(learnFeedBoilerplate(bodies).isEmpty)
    }

    @Test
    fun `boilerplate is removed from the start and end of an article`() {
        val boilerplate = learnFeedBoilerplate(articles(6))

        val stripped = stripFeedBoilerplate(article("Fresh story body"), boilerplate)

        assertFalse(stripped.contains("Preferred Source"))
        assertFalse(stripped.contains("newsletter"))
        assertTrue(stripped.contains("Fresh story body"))
    }

    @Test
    fun `boilerplate in the middle of an article is kept`() {
        val boilerplate = learnFeedBoilerplate(articles(6))
        val html = "<p>Opening paragraph</p>$newsletter<p>Closing paragraph</p>"

        assertEquals(html, stripFeedBoilerplate(html, boilerplate))
    }

    @Test
    fun `an article made only of boilerplate is left untouched`() {
        val boilerplate = learnFeedBoilerplate(articles(6))
        val html = promotion + newsletter

        assertEquals(html, stripFeedBoilerplate(html, boilerplate))
    }

    @Test
    fun `boilerplate survives an encode and decode round trip`() {
        val boilerplate = learnFeedBoilerplate(articles(6))

        assertEquals(boilerplate, FeedBoilerplate.decode(boilerplate.encode()))
        assertTrue(FeedBoilerplate.decode("").isEmpty)
    }

    @Test
    fun `previews skip the learned boilerplate`() {
        val boilerplate = learnFeedBoilerplate(articles(6))

        val preview = extractArticlePreview(article("Apple's biggest tablet drops in price"), boilerplate)

        assertEquals("Apple's biggest tablet drops in price", preview)
    }

    @Test
    fun `previews drop a changing byline placed before the learned boilerplate`() {
        val boilerplate = learnFeedBoilerplate(articles(6))
        val html = "<p>By Joe Example</p>${article("The story starts here.")}"

        assertEquals("The story starts here.", extractArticlePreview(html, boilerplate))
    }

    @Test
    fun `previews keep a short headline placed before an image credit`() {
        val html = "<h1>NASA finds water on Mars</h1><p>Image credit: NASA</p><p>Details follow.</p>"
        assertEquals("NASA finds water on Mars Details follow.", extractArticlePreview(html))
        val plain = html.replace("h1>", "p>")
        assertEquals("NASA finds water on Mars Details follow.", extractArticlePreview(plain))
    }

    @Test
    fun `previews drop image credits`() {
        val html = "<div><div><span>Credit:</span> <a href=\"https://example.com\">Maker</a></div></div><p>Story.</p>"

        assertEquals("Story.", extractArticlePreview(html))
    }

    @Test
    fun `previews separate adjacent inline elements`() {
        val preview = extractArticlePreview(promotion + "<p>Story</p>")

        assertEquals("Add Example Tech on Google: Preferred Source Google Discover Story", preview)
    }

    @Test
    fun `previews keep words split only by inline formatting`() {
        assertEquals("A bold claim.", extractArticlePreview("<p>A <b>bold</b> claim.</p>"))
    }

    private fun articles(count: Int): List<String> = List(count) { index -> article("Story number $index") }

    private fun article(body: String): String = "$promotion<p>$body</p>$newsletter"
}
