package com.hiosdra.hreader.adapter.tts.pronunciation

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenFormTest {
    @Test
    fun `numbers follow the separators of the language`() {
        assertEquals("<1234>", spoken("es", "1.234"))
        assertEquals("<1234.5>", spoken("it", "1.234,5"))
        assertEquals("<3.5>", spoken("fr", "3,5"))
        assertEquals("<12000>", spoken("fr", "12\u202f000"))
        assertEquals("<1234>", spoken("ja", "1,234"))
        assertEquals("<100000>", spoken("hi", "1,00,000"))
        assertEquals("<500>", spoken("hi", "५००"))
        assertEquals("<2026>", spoken("pt", "2026"))
    }

    @Test
    fun `a Japanese decimal point is spoken`() {
        assertEquals("三点五", SpokenForm("ja") { _, _ -> "三・五" }.of("3.5"))
    }

    @Test
    fun `currencies and percents follow the number`() {
        assertEquals("<5> dólares", spoken("es", "$5"))
        assertEquals("<5> euros", spoken("fr", "5 €"))
        assertEquals("<20> per cento", spoken("it", "20%"))
        assertEquals("<20>パーセント", spoken("ja", "20%"))
    }

    @Test
    fun `short acronyms are spelled and long ones are words`() {
        assertEquals("la uve pe ene", spoken("es", "la VPN"))
        assertEquals("la NASA", spoken("es", "la NASA"))
        assertEquals("l'u euh", spoken("fr", "l'UE"))
        assertEquals("BREVE", spoken("it", "BREVE"))
    }

    @Test
    fun `times and addresses are readable`() {
        assertEquals("<15> <30>", spoken("it", "15:30"))
        assertEquals("example.com e", spoken("it", "https://www.example.com &"))
    }

    private fun spoken(language: String, text: String) =
        SpokenForm(language) { number, _ -> "<$number>" }.of(text).trim().replace(Regex(" +"), " ")
}
