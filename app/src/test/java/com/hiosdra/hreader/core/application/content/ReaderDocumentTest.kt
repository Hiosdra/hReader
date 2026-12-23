package com.hiosdra.hreader.core.application.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderDocumentTest {
    private fun prepared(html: String) = prepareArticleImages(html, "https://example.com/", "Media").html

    private fun marks(html: String) = prepared(html).contains(INLINE_IMAGE_CLASS)

    @Test
    fun `emoji and declared icons stay in the line of text`() {
        assertTrue(marks("<p>Hello <img class='emoji' src='/a.png'> world</p>"))
        assertTrue(marks("<p>Hello <img src='https://s.w.org/images/core/emoji/14/1f600.png'> world</p>"))
        assertTrue(marks("<p>Hello <img width='18' height='18' src='/a.png'> world</p>"))
    }

    @Test
    fun `photos keep their own block`() {
        assertFalse(marks("<p><img src='/photo.jpg'> A caption follows</p>"))
        assertFalse(marks("<p>Text <img width='640' height='20' src='/photo.jpg'></p>"))
        assertFalse(marks("<figure><img width='32' src='/icon.png'><figcaption>Icon</figcaption></figure>"))
        assertFalse(marks("<p><img width='32' height='32' src='/icon.png'></p>"))
    }

    @Test
    fun `dead page controls disappear with the list items that held them`() {
        val html = prepared("<ul><li><button>Read later</button></li><li>Fact</li></ul><p>Body</p><input value='x'>")

        assertFalse(html.contains("Read later"))
        assertFalse(html.contains("<input"))
        assertEquals(1, Regex("<li>").findAll(html).count())
        assertTrue(html.contains("Body"))
    }

    @Test
    fun `controls that wrap a picture or a question keep their content`() {
        assertTrue(prepared("<button><img src='/photo.jpg'></button>").contains("photo.jpg"))
        val question = prepared("<h3><button aria-expanded='false'>Why now?</button></h3><p>Because.</p>")
        assertTrue(question.contains("Why now?"))
        assertFalse(question.contains("<button"))
    }

    @Test
    fun `share icons and empty advert slots disappear while drawings stay`() {
        val html = prepared(
            "<p><a href='https://example.com/share'><svg width='1200'><path d='M0 0'/></svg></a></p>" +
                "<ins class='adsbygoogle'></ins><figure><svg width='300'><path d='M1 1'/></svg></figure><p>Body</p>"
        )

        assertFalse(html.contains("1200"))
        assertFalse(html.contains("adsbygoogle"))
        assertFalse(html.contains("example.com/share"))
        assertTrue(html.contains("300"))
        assertTrue(html.contains("Body"))
    }
}
