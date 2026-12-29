package com.hiosdra.hreader.core.application.content

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.ceil

class ReadingTimeTest {
    @Test
    fun `counts the words the reader sees`() {
        assertEquals(1, readingMinutes("<p>One short sentence.</p>"))
        assertEquals(4, readingMinutes("<p>" + "word ".repeat(1000) + "</p>"))
        assertNull(readingMinutes("<img src='a.png'>"))
    }

    @Test
    fun `counts characters in scripts without spaces`() {
        assertEquals(2, readingMinutes("<p>" + "字".repeat(1000) + "</p>"))
    }

    @Test
    fun `short feed text is not trusted`() {
        assertNull(credibleFeedMinutes(1))
        assertNull(credibleFeedMinutes(null))
        assertEquals(5, credibleFeedMinutes(5))
    }

    @Test
    fun `matches Jsoup word counting across varied HTML edge cases`() {
        val samples = listOf(
            "a < b",
            "<p>a < b and c > d</p>",
            "I <3 it's great",
            "<p>I <3 it's " + "word ".repeat(260) + "</p>",
            "<p>x <= 5 and y < 10 and z > 20</p>",
            "<!-- <p>hidden comment words " + "word ".repeat(400) + "</p> --><p>Visible</p>",
            "<!-- unclosed comment " + "word ".repeat(400),
            "<p>hello <b>world",
            "<p>hello <span attr=\"unclosed",
            "<a title=\"a > b\" data-x='c > d'>link text</a>",
            "<script>// don't break\nif (a < b) { const x = 'word '.repeat(500); }</script><p>Real text</p>",
            "<style>div > p { content: 'a > b'; }</style><p>Styled text</p>",
            "<p>&nbsp;&amp;&lt;&gt;&rsquo;&#160;It&rsquo;s fast &amp; reliable.</p>",
            "<p>&nbsp;</p>",
            (1..300).joinToString("") { "<p>word</p>" },
            "<p>Mixed 中文 and English don't-stop words</p>",
            "<!DOCTYPE html><?xml version=\"1.0\"?><p>Body</p>",
            "<img src='a.png'><br><hr>"
        )

        samples.forEach { html ->
            assertEquals("Mismatch for: $html", jsoupReadingMinutes(html), readingMinutes(html))
        }
    }

    private fun jsoupReadingMinutes(html: String): Int? {
        val word = Regex("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*")
        val unspaced = Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]")
        val text = Jsoup.parseBodyFragment(html).body().text()
        val characters = unspaced.findAll(text).count()
        val words = word.findAll(unspaced.replace(text, " ")).count()
        if (words + characters == 0) return null
        val minutes = words.toDouble() / 250 + characters.toDouble() / 500
        return ceil(minutes).toInt()
    }
}
