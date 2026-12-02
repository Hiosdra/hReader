package com.hiosdra.hreader.adapter.ai.gemma

import com.hiosdra.hreader.core.application.curation.TitleForSuggestion
import com.squareup.moshi.Moshi
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GemmaCurationAssistantTest {
    private val assistant = GemmaCurationAssistant(
        engine = mockk(),
        moshi = Moshi.Builder().build(),
        language = { "Polish" },
        logWarning = {}
    )

    @Test
    fun `mute rules are read from json surrounded by prose`() {
        val raw = "Sure! ```json\n{\"rules\":[{\"name\":\"Deals\",\"keywords\":[\"record low\",\"% off\"]," +
            "\"reason\":\"Skipped\"},{\"name\":\"\",\"keywords\":[\"x\"]}]}\n```"

        val rules = assistant.parseMuteRules(raw)

        assertEquals(1, rules.size)
        assertEquals(listOf("record low", "% off"), rules.single().keywords)
    }

    @Test
    fun `topics accept article numbers written as numbers or strings`() {
        val raw = "{\"topics\":[{\"title\":\"Phones\",\"summary\":\"S\",\"articles\":[1,\"#4\",\"x\"]}]}"

        val topics = assistant.parseTopics(raw)

        assertEquals(listOf(1, 4), topics.single().articleNumbers)
    }

    @Test
    fun `complete topics are recovered from an answer cut off mid-way`() {
        val raw = "{\"topics\":[{\"title\":\"Phones\",\"summary\":\"S\",\"articles\":[1,2]}," +
            "{\"Topic\":\"Deals\",\"Description\":\"D\",\"ids\":\"3, 5\"},{\"title\":\"Cut"

        val topics = assistant.parseTopics(raw)

        assertEquals(listOf("Phones", "Deals"), topics.map { it.title })
        assertEquals(listOf(3, 5), topics[1].articleNumbers)
        assertEquals("D", topics[1].summary)
    }

    @Test
    fun `answers without the expected list are rejected`() {
        assertThrows(CurationParseException::class.java) { assistant.parseTopics("no json here") }
    }

    @Test
    fun `prompts mark opened titles and ask for the reader's language`() {
        val prompt = assistant.muteRulesPrompt(
            "Tech",
            listOf(TitleForSuggestion("Read me", opened = true), TitleForSuggestion("Skip me", opened = false))
        )

        assertTrue(prompt.contains("- [OPENED] Read me"))
        assertTrue(prompt.contains("- Skip me"))
        assertTrue(prompt.contains("in Polish"))
    }
}
