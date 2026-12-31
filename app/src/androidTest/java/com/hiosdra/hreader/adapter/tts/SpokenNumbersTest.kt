package com.hiosdra.hreader.adapter.tts

import com.hiosdra.hreader.adapter.tts.pronunciation.IcuNumberWords
import com.hiosdra.hreader.adapter.tts.pronunciation.SpokenForm
import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenNumbersTest {
    private val numbers = IcuNumberWords()

    @Test
    fun writesNumbersInEveryLanguageOfKokoro() {
        val expected = mapOf(
            "es" to "veintiuno",
            "fr" to "vingt-et-un",
            "it" to "ventuno",
            "pt" to "vinte e um",
            "hi" to "इक्कीस",
            "ja" to "二十一"
        )
        assertEquals(expected, expected.mapValues { (language, _) -> numbers.of(21, language).replace("\u00ad", "") })
    }

    @Test
    fun androidUnderstandsThePatternsOfSpokenForms() {
        val expected = mapOf(
            "es" to "veintiuno cinco",
            "fr" to "vingt-et-un cinq",
            "it" to "ventuno cinque",
            "pt" to "vinte e um cinco",
            "hi" to "इक्कीस पाँच",
            "ja" to "二十一 五"
        )
        val spoken = expected.mapValues { (language, _) ->
            SpokenForm(language, numbers).of("21:05").trim().replace(Regex(" +"), " ")
        }
        assertEquals(expected, spoken)
    }
}
