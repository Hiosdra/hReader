package com.hiosdra.hreader.adapter.tts.pronunciation

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JapanesePronunciationTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val japanese by lazy {
        val readings = folder.root.resolve("readings.txt")
        readings.writeText(
            """
            東京	/toɯkjoɯ/
            私	/atai/, /ɰᵝataɕi/
            食べる	/tabeɾɯ/
            行く	/ikɯ/
            国	/kɯni/
            学校	/gakːoɯ/
            年	/toɕi/
            千九百	/seɴkjɯɯçjakɯ/
            新聞	/ɕiɴbɯɴ/
            """.trimIndent() + "\n"
        )
        JapanesePronunciation(PronunciationLexicon(readings, separator = '\t'))
    }

    @Test
    fun `words are read from the list and common ones as usual`() {
        assertEquals("toːkʲoː", japanese.of("東京"))
        assertEquals("βataɕi", japanese.of("私"))
        assertEquals("ɡaʔkoː", japanese.of("学校"))
        assertEquals("ɕimbɯɴ", japanese.of("新聞"))
    }

    @Test
    fun `particles are read as they sound`() {
        assertEquals("toːkʲoːβa", japanese.of("東京は"))
        assertEquals("toːkʲoːe", japanese.of("東京へ"))
        assertEquals("haɾɯ", japanese.of("はる"))
    }

    @Test
    fun `inflected words are read from their dictionary form`() {
        assertEquals("tabeta", japanese.of("食べた"))
        assertEquals("ikʲimasɨ", japanese.of("行きます"))
        assertEquals("kɯɲino", japanese.of("国の"))
    }

    @Test
    fun `kana follows its syllables`() {
        assertEquals("kʲoː", japanese.of("きょう"))
        assertEquals("koːçiː", japanese.of("コーヒー"))
        assertEquals("ɕa", japanese.of("しゃ"))
        assertEquals("ɸaiɾɯ", japanese.of("ファイル"))
        assertEquals("βebɯ", japanese.of("ウェブ"))
        assertEquals("saŋka", japanese.of("さんか"))
    }

    @Test
    fun `a year after a number is a counter`() {
        assertEquals("seŋkʲɨːçakɯneɴ", japanese.of("千九百年"))
    }
}
