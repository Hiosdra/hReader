package com.hiosdra.hreader.adapter.tts

import com.hiosdra.hreader.adapter.tts.pronunciation.IcuNumberWords
import org.junit.Assert.assertEquals
import org.junit.Test

class IcuNumberWordsTest {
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
}
