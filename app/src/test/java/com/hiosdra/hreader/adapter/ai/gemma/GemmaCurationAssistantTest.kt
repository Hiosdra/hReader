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
    fun `noise numbers are read as numbers or strings from json surrounded by prose`() {
        val raw = "Here you go: {\"noise\":[1,\"#4\",\"x\"]}"

        assertEquals(setOf(1, 4), assistant.parseNoise(raw))
    }

    @Test
    fun `an empty noise list means everything is valuable`() {
        assertEquals(emptySet<Int>(), assistant.parseNoise("{\"noise\":[]}"))
    }

    @Test
    fun `answers without the expected list are rejected`() {
        assertThrows(CurationParseException::class.java) { assistant.parseNoise("no json here") }
        assertThrows(CurationParseException::class.java) { assistant.parseNoise("{\"other\":[1]}") }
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

    @Test
    fun `the noise prompt lists the numbered articles of one feed`() {
        val prompt = assistant.noisePrompt("Tech", listOf("1. Phone review — Hands on", "2. 30% off chargers"))

        assertTrue(prompt.contains("Feed: Tech"))
        assertTrue(prompt.contains("2. 30% off chargers"))
    }

    @Test
    fun `the noise prompt names what the reader rescued before`() {
        val withKept = assistant.noisePrompt("Tech", listOf("1. Phone review"), listOf("Kernel release notes"))
        val withoutKept = assistant.noisePrompt("Tech", listOf("1. Phone review"))

        assertTrue(withKept.contains("- Kernel release notes"))
        assertTrue(!withoutKept.contains("rescued"))
    }
}
