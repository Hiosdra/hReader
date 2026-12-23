package com.hiosdra.hreader.presentation.article

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleReaderScriptTest {
    @Test
    fun `image addresses cannot leave their string`() {
        val script = readerLayoutScript(listOf("https://example.com/a.png?x=\"]);alert('1')//"))
        assertTrue(script.contains("https://example.com/a.png?x=\\u0022\\u005d);alert(\\u00271\\u0027)//"))
        assertFalse(script.contains("x=\"]"))
    }
}
