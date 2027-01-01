package com.hiosdra.hreader.adapter.tts.pronunciation

import com.hiosdra.hreader.adapter.tts.SherpaModelFiles
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KokoroPhonemizerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val phonemizer by lazy {
        folder.root.resolve("english.txt").writeText(
            """
            hello h ə l ˈ O
            world w ˈ ɜ ɹ l d
            wonderful w ˈ ʌ n d ə ɹ f ə l
            world x
            t t ˈ i
            v v ˈ i
            """.trimIndent() + "\n"
        )
        folder.root.resolve("chinese.txt").writeText("今 ʨ i n →\n今天 ʨ i n → t ʰ j ɛ n →\n好 x a u ↓\n")
        KokoroPhonemizer.open(
            folder.root,
            SherpaModelFiles.Kokoro("model", "voices", "tokens", "english.txt", "chinese.txt", "missing", "missing", "missing")
        )
    }

    @Test
    fun `punctuation and spaces are kept as in the text`() {
        assertEquals(listOf("həlˈO, wˈɜɹld!"), phonemizer.sentences("Hello,  world!"))
        assertEquals(listOf("həlˈO, wˈɜɹld!"), phonemizer.sentences("Hello , world !"))
        assertEquals(listOf("\"həlˈO\" (wˈɜɹld)"), phonemizer.sentences("\"Hello\" (world)"))
        assertEquals(listOf("həlˈO, wˈɜɹld"), phonemizer.sentences("Hello - world"))
        assertEquals(listOf("həlˈO wˈɜɹld"), phonemizer.sentences("hello-world"))
    }

    @Test
    fun `sentences are separate and short ones join the previous`() {
        assertEquals(
            listOf("wˈʌndəɹfəl wˈɜɹld. həlˈO!", "wˈʌndəɹfəl wˈɜɹld?"),
            phonemizer.sentences("Wonderful world. Hello! Wonderful world?")
        )
        assertEquals(listOf("\"wˈʌndəɹfəl!\"", "wˈʌndəɹfəl…"), phonemizer.sentences("\"Wonderful!\" Wonderful..."))
    }

    @Test
    fun `a sentence goes on after a semicolon and before a small letter`() {
        assertEquals(
            listOf("wˈʌndəɹfəl wˈɜɹld; wˈʌndəɹfəl wˈɜɹld."),
            phonemizer.sentences("Wonderful world; wonderful world.")
        )
        assertEquals(
            listOf("wˈʌndəɹfəl wˈɜɹld. wˈʌndəɹfəl wˈɜɹld."),
            phonemizer.sentences("Wonderful world. wonderful world.")
        )
    }

    @Test
    fun `a sentence too long for the voice is divided at a pause`() {
        val clause = List(20) { "wonderful" }.joinToString(" ")

        val sentences = phonemizer.sentences("$clause, $clause, $clause.")

        assertEquals(3, sentences.sumOf { sentence -> sentence.count { it in ",." } })
        assertTrue(sentences.size > 1 && sentences.all { it.length <= 500 && it.last() in ",." })
    }

    @Test
    fun `Chinese text is matched by the longest known phrase`() {
        assertEquals(listOf("ʨin→tʰjɛn→xau↓."), phonemizer.sentences("今天好。"))
        assertEquals(listOf("tˌivˈi ʨin→xau↓"), phonemizer.sentences("TV 今好"))
    }

    @Test
    fun `each language has its own pronunciation`() {
        assertEquals(listOf("ˈola, mˈundo."), phonemizer.sentences("Hola, mundo.", "es"))
        assertEquals(listOf("həlˈO"), phonemizer.sentences("Hello", "hi"))
    }

    @Test
    fun `text without words gives no sentences`() {
        assertEquals(emptyList<String>(), phonemizer.sentences("*** ... !"))
    }

    @Test
    fun `the first pronunciation of a repeated word wins`() {
        phonemizer
        val lexicon = PronunciationLexicon(folder.root.resolve("english.txt"))
        assertEquals("wˈɜɹld", lexicon["world"])
        assertNull(lexicon["worl"])
        assertNull(lexicon["missing"])
    }

    @Test
    fun `tokens are read from the voice and surrounded by silence`() {
        val file = folder.root.resolve("tokens.txt")
        file.writeText("; 1\n  16\nh 50\nˈ 156\n")
        assertArrayEquals(longArrayOf(0, 50, 16, 156, 0), KokoroTokens(file).of("h ?ˈ"))
    }
}
