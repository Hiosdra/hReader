package com.hiosdra.hreader.adapter.tts.pronunciation

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguagePronunciationTest {
    @Test
    fun `Spanish follows its spelling`() {
        val expected = mapOf(
            "ciudad" to "θjuðˈað", "España" to "espˈaɲa", "energía" to "enerxˈia".replace("r", "ɾ"),
            "guerra" to "ɡˈera", "pingüino" to "piŋɡwˈino", "queso" to "kˈeso", "hoy" to "ˈoɪ", "aire" to "ˈIɾe",
            "educación" to "eðukaθjˈon", "México" to "mˈexiko", "llave" to "ʎˈaβe", "de" to "de"
        )
        assertEquals(expected, expected.mapValues { (word, _) -> SpanishPronunciation.of(word, null, null) })
    }

    @Test
    fun `Spanish stops soften inside a phrase`() {
        assertEquals("ðˈos", SpanishPronunciation.of("dos", "los", null))
        assertEquals("dˈos", SpanishPronunciation.of("dos", "con", null))
    }

    @Test
    fun `French is stressed at the end and joins words`() {
        val french = learned(FrenchSounds, "amis" to "ami", "machine" to "maʃin", "énergie" to "enɛʁʒi", "gâteau" to "ɡato")
        assertEquals("maʃˈin", french.of("Machine", null, null))
        assertEquals("lenɛʁʒˈi", french.of("l'énergie", null, null))
        assertEquals("lez", french.of("les", null, "amis"))
        assertEquals("le", french.of("les", null, "gâteau"))
        assertEquals("le", french.of("les", "amis", null))
    }

    @Test
    fun `Italian stress follows open vowels, accents and endings`() {
        val italian = learned(
            ItalianSounds, "storia" to "stɔrja", "città" to "t͡ʃitta", "politica" to "politika", "numeri" to "numeri",
            "stato" to "stato", "stazione" to "statt͡sjone", "anno" to "anno"
        )
        assertEquals("stˈɔria", italian.of("storia", null, null))
        assertEquals("ʧitːˈa", italian.of("città", null, null))
        assertEquals("polˈitika", italian.of("politica", null, null))
        assertEquals("nˈumerɪ", italian.of("numeri", null, null))
        assertEquals("staʦiˈone", italian.of("stazione", null, null))
        assertEquals("dellˈanno", italian.of("dell'anno", null, null))
    }

    @Test
    fun `Portuguese stress follows the spelling`() {
        val portuguese = learned(
            PortugueseSounds, "cidade" to "sidad͡ʒi", "região" to "ʁeʒiɐ\u0303w\u0303", "colônia" to "kolonjɐ",
            "final" to "finaw", "cidades" to "sidad͡ʒis", "alemã" to "alemɐ\u0303"
        )
        assertEquals("sidˈaʤy", portuguese.of("cidade", null, null))
        assertEquals("sidˈaʤyz", portuguese.of("cidades", null, "e"))
        assertEquals("xeʒiˈɐ\u0303ʊ\u0303", portuguese.of("região", null, null))
        assertEquals("kolˈonjæ", portuguese.of("colônia", null, null))
        assertEquals("finˈW", portuguese.of("final", null, null))
    }

    @Test
    fun `Hindi stresses the last heavy syllable before the end`() {
        val hindi = learned(
            HindiSounds, "सरकार" to "s̪əɾkäːɾ", "राजधानी" to "ɾäːd͡ʒd̪ʱäːn̪iː", "नगर" to "n̪əɡəɾ", "दिल्ली" to "d̪ɪl̪l̪iː"
        )
        assertEquals("səɾkˈaːɾ", hindi.of("सरकार", null, null))
        assertEquals("ɾaːɟdʰˈaːni", hindi.of("राजधानी", null, null))
        assertEquals("nˈʌɡəɾ", hindi.of("नगर", null, null))
        assertEquals("dˈɪlli", hindi.of("दिल्ली", null, null))
    }

    @Test
    fun `a word is guessed once`() {
        val guessed = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val french = LearnedPronunciation("fra", FrenchSounds) { word, language ->
            guessed += "$language $word"
            "ʃa"
        }
        french.prepare(listOf("Chat", "chat", "et"))
        assertEquals("ʃˈa", french.of("chat", null, null))
        assertEquals(listOf("fra chat"), guessed.toList())
    }

    private fun learned(sounds: LanguageSounds, vararg words: Pair<String, String>): LearnedPronunciation {
        val known = words.toMap()
        return LearnedPronunciation("test", sounds) { word, _ -> known.getValue(word) }
    }
}
