package com.hiosdra.hreader.adapter.tts.pronunciation

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class GraphemeToPhonemeModelTest {
    private val model = GraphemeToPhonemeModel(
        File(checkNotNull(javaClass.getResource("/pronunciation/tiny-model.safetensors")).toURI())
    )

    @Test
    fun `gives the same sounds as the reference implementation`() {
        val expected = mapOf(
            "hello" to "həlˈO",
            "world" to "wˈɜɹld",
            "o'neil" to "OnˈAl",
            "jaxa" to "ʤˈæksə",
            "Kyiv" to "kˈiv",
            "internationalization" to "ˌɪnəɹnˌæʃənᵊləzˈAʃən",
            "hold" to "ʤˈnˈɜɹ",
            "wing" to "wˈn",
            "Kubernetes" to "Onˈ",
            "relax" to "hɹˈk"
        )
        assertEquals(expected, expected.mapValues { (word, _) -> model.phonemes(word) })
    }

    @Test
    fun `a word without known letters is silent`() {
        assertEquals("", model.phonemes("їжак"))
    }
}
