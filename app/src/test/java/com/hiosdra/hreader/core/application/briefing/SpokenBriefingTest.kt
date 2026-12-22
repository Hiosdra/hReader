package com.hiosdra.hreader.core.application.briefing

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class SpokenBriefingTest {
    private fun spoken(title: String, preview: String) =
        BriefArticle(1, ItemKey("f", "u"), "Ars", title, Instant.EPOCH, preview)
            .let { spokenStory(Pick(it, listOf(it), Reason.FRESH), null, "pl").text }

    @Test
    fun sentencesCutByThePreviewLimitAreNotRead() {
        assertEquals("Ars. New phone. It is out now.", spoken("New phone", "It is out now. The price has not been anno"))
        assertEquals("Ars. New phone.", spoken("New phone", "The price has not been anno"))
        assertEquals("Ars. New phone.", spoken("New phone", "The price has not been…"))
    }

    @Test
    fun aTitleRepeatedByThePreviewIsReadOnce() {
        assertEquals("Ars. Is it out? Yes, it is.", spoken("Is it out?", "Is it out? Yes, it is."))
    }

    @Test
    fun longPreviewsEndAfterAWholeSentence() {
        val sentence = "This sentence has a fair number of characters in it to fill the space up nicely."
        assertEquals("$sentence $sentence $sentence", completeSentences(List(6) { sentence }.joinToString(" ")))
    }
}
