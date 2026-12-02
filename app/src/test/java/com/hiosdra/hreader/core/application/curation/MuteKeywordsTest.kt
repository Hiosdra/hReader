package com.hiosdra.hreader.core.application.curation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class MuteKeywordsTest {
    @Test
    fun `keywords match whole words regardless of case`() {
        assertTrue(titleMatchesMuteKeywords("Best Deal on the Pixel 10", listOf("deal")))
        assertFalse(titleMatchesMuteKeywords("The ideal phone for travel", listOf("deal")))
    }

    @Test
    fun `keywords that start or end with symbols match inside numbers`() {
        assertTrue(titleMatchesMuteKeywords("Kindle is 50% off today", listOf("% off")))
        assertTrue(titleMatchesMuteKeywords("Save \$350 on the iPad", listOf("save $")))
    }

    @Test
    fun `phrases must appear as written`() {
        assertTrue(titleMatchesMuteKeywords("Headphones drop to a record low", listOf("record low")))
        assertFalse(titleMatchesMuteKeywords("A record of low prices", listOf("record low")))
    }

    @Test
    fun `normalization trims, lowercases, drops duplicates and caps the list`() {
        assertEquals(
            listOf("deal", "record low", "a", "b", "c", "d"),
            normalizeMuteKeywords(listOf(" Deal ", "deal", "Record Low", "", "a", "b", "c", "d", "e"))
        )
    }

    @Test
    fun `rules apply only to their own feed`() {
        val rules = listOf(MuteRule("1", "https://a.example/feed", "A", "Deals", listOf("deal"), Instant.EPOCH))

        assertTrue(rules.mutes("https://a.example/feed", "Great deal"))
        assertFalse(rules.mutes("https://b.example/feed", "Great deal"))
    }

    @Test
    fun `rule keys ignore keyword order and case`() {
        assertEquals(muteRuleKey("feed", listOf("B", "a")), muteRuleKey("feed", listOf("a", "b")))
    }
}
