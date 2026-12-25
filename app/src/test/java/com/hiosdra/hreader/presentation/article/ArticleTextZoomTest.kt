package com.hiosdra.hreader.presentation.article

import org.junit.Assert.assertEquals
import org.junit.Test

class ArticleTextZoomTest {
    @Test
    fun `article text follows the system font size and the reader setting together`() {
        assertEquals(100, articleTextZoom(textScale = 1f, systemFontScale = 1f))
        assertEquals(130, articleTextZoom(textScale = 1f, systemFontScale = 1.3f))
        assertEquals(240, articleTextZoom(textScale = 1.2f, systemFontScale = 2f))
        assertEquals(135, articleTextZoom(textScale = 5f, systemFontScale = 1f))
    }
}
