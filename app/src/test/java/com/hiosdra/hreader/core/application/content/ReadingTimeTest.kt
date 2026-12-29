package com.hiosdra.hreader.core.application.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
    fun `ignores scripts styles comments and separates block words`() {
        assertNull(readingMinutes("<script>const x = 'hello world';</script><style>body{color:red}</style><!-- comment -->"))
        assertEquals(2, readingMinutes((1..300).joinToString("") { "<p>word</p>" }))
        assertEquals(1, readingMinutes("<p>It&rsquo;s fast &amp; reliable.</p>"))
    }
}
