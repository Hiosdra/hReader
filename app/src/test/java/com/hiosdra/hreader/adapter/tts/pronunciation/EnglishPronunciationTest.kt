package com.hiosdra.hreader.adapter.tts.pronunciation

import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishPronunciationTest {
    private val lexicon = mapOf(
        "country" to "kˈʌntɹi", "launch" to "lˈɔnʧ", "service" to "sˈɜɹvəs", "make" to "mˈAk", "stop" to "stˈɑp",
        "create" to "kɹiˈAt", "need" to "nˈid", "chat" to "ʧˈæt", "space" to "spˈAs", "world" to "wˈɜɹld",
        "cafe" to "kæfˈA", "carry" to "kˈæɹi", "nasa" to "nˈæsə", "a" to "A", "c" to "sˈi", "e" to "ˈi",
        "g" to "ʤˈi", "h" to "ˈAʧ", "l" to "ˈɛl", "m" to "ˈɛm", "o" to "ˈO", "p" to "pˈi", "t" to "tˈi", "u" to "jˈu",
        "x" to "ˈɛks"
    )
    private val guessed = mutableListOf<String>()
    private val pronunciation = EnglishPronunciation(lexicon::get) { word ->
        guessed += word
        "<$word>"
    }

    @Test
    fun `regular endings follow the sound of the known word`() {
        assertEquals("kˈʌntɹiz", pronunciation.of("countries"))
        assertEquals("sˈɜɹvəsᵻz", pronunciation.of("Services"))
        assertEquals("mˈAks", pronunciation.of("makes"))
        assertEquals("lˈɔnʧt", pronunciation.of("launched"))
        assertEquals("nˈidᵻd", pronunciation.of("needed"))
        assertEquals("kɹiˈAɾᵻd", pronunciation.of("created"))
        assertEquals("kˈæɹid", pronunciation.of("carried"))
        assertEquals("stˈɑpt", pronunciation.of("stopped"))
        assertEquals("stˈɑpɪŋ", pronunciation.of("stopping"))
        assertEquals("mˈAkɪŋ", pronunciation.of("MAKING"))
        assertEquals("wˈɜɹldz", pronunciation.of("world's"))
        assertEquals(emptyList<String>(), guessed)
    }

    @Test
    fun `acronyms are spelled with the stress on the last letter`() {
        assertEquals("ʤˌipˌijˈu", pronunciation.of("GPU"))
        assertEquals("ʤˌipˌijˈuz", pronunciation.of("GPUs"))
        assertEquals("ˌAʧtˌiˌɛmˈɛl", pronunciation.of("html"))
        assertEquals("ˌɛmˌɛmˈA", pronunciation.of("MMA"))
        assertEquals("sˌiˌiˈOz", pronunciation.of("CEO's"))
        assertEquals("nˈæsə", pronunciation.of("NASA"))
        assertEquals("<jaxa>", pronunciation.of("JAXA"))
    }

    @Test
    fun `joined names are read by their parts`() {
        assertEquals("ʧˈætʤˌipˌitˌi", pronunciation.of("ChatGPT"))
        assertEquals("spˈAsˌɛks", pronunciation.of("SpaceX"))
        assertEquals("<mclaren>", pronunciation.of("McLaren"))
    }

    @Test
    fun `accents do not hide a known word`() {
        assertEquals("kæfˈA", pronunciation.of("café"))
        assertEquals("<lodz>", pronunciation.of("Łódź"))
    }

    @Test
    fun `an unknown word is guessed once`() {
        assertEquals("<zelenskyy>z", pronunciation.of("Zelenskyy's").replace("ᵻ", ""))
        pronunciation.of("Zelenskyy")
        assertEquals(listOf("zelenskyy"), guessed)
    }

    @Test
    fun `an unknown word is spelled while the model is missing`() {
        assertEquals("tˌiˌOˌipˈi", EnglishPronunciation(lexicon::get) { null }.of("toep"))
    }

    @Test
    fun `a word in another alphabet is silent`() {
        assertEquals("", pronunciation.of("Київ"))
    }
}
