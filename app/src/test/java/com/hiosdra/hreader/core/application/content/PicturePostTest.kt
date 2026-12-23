package com.hiosdra.hreader.core.application.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PicturePostTest {

    private val navigation = (1..12).joinToString("") { "<li><a href=\"/$it\">Archive page $it</a></li>" }

    @Test
    fun `comic keeps its punchline as visible text`() {
        val post = picturePostOrNull("""<img src="https://example.com/c.png" title="We never had to learn it."/>""")

        assertNotNull(post)
        assertTrue(post!!.contains("<p>We never had to learn it.</p>"))
    }

    @Test
    fun `caption already in the text is not repeated`() {
        val html = """<img src="https://example.com/c.png" title="A longer caption"/><p>A longer caption</p>"""

        assertEquals(html, picturePostOrNull(html))
    }

    @Test
    fun `file names do not become captions`() {
        val html = """<img src="https://example.com/c.png" title="IMG_2031"/>"""

        assertEquals(html, picturePostOrNull(html))
    }

    @Test
    fun `articles and tracking pixels are not picture posts`() {
        assertNull(picturePostOrNull("""<img src="https://example.com/c.png"/><p>${"Long article text. ".repeat(40)}</p>"""))
        assertNull(picturePostOrNull("""<p>Teaser</p><img src="https://example.com/p.gif" width="1" height="1"/>"""))
        assertNull(picturePostOrNull("<p>Only text</p>"))
        assertNull(picturePostOrNull(null))
    }

    @Test
    fun `site chrome is recognized as navigation`() {
        val footer = "<p>This means you are free to copy and share these comics but not to sell them.</p>"

        assertTrue(isMostlyPageNavigation("<ul>$navigation</ul><img src=\"/c.png\"/>$footer"))
    }

    @Test
    fun `page of linked images without any prose is navigation`() {
        val banners = (1..12).joinToString("") { "<a href=\"/$it\"><img src=\"/$it.png\"/></a>" }

        assertTrue(isMostlyPageNavigation("$banners<div>Posted December 21, 2026</div>"))
    }

    @Test
    fun `article surrounded by links is not navigation`() {
        val paragraph = "<p>${"The telescope recorded a young system with two growing planets. ".repeat(4)}</p>"

        assertFalse(isMostlyPageNavigation("<ul>$navigation</ul>${paragraph.repeat(4)}"))
    }

    @Test
    fun `short clean extraction is not navigation`() {
        assertFalse(isMostlyPageNavigation("<p>A short news flash with <a href=\"/a\">one link</a>.</p>"))
    }
}
