package com.hiosdra.hreader.adapter.tts.pronunciation

import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishSpokenFormTest {
    @Test
    fun `numbers are read the way they are said`() {
        assertSpoken("zero", "0")
        assertSpoken("forty two", "42")
        assertSpoken("one hundred five", "105")
        assertSpoken("one thousand two hundred thirty four", "1,234")
        assertSpoken("five million", "5000000")
        assertSpoken("zero zero seven", "007")
        assertSpoken("three point one four", "3.14")
        assertSpoken("minus five", "-5")
        assertSpoken("one , two , three", "1,2,3")
    }

    @Test
    fun `years are read in pairs`() {
        assertSpoken("in twenty twenty six", "in 2026")
        assertSpoken("nineteen oh five", "1905")
        assertSpoken("nineteen hundred", "1900")
        assertSpoken("two thousand eight", "2008")
        assertSpoken("the nineteen nineties", "the 1990s")
        assertSpoken("the nineteen nineties", "the 1990's")
        assertSpoken("the sixties", "the 60s")
        assertSpoken("two thousand twenty six", "2,026")
    }

    @Test
    fun `ordinals and hours are read as words`() {
        assertSpoken("first second third", "1st 2nd 3rd")
        assertSpoken("the twenty first", "the 21st")
        assertSpoken("the twentieth", "the 20th")
        assertSpoken("at ten thirty", "at 10:30")
        assertSpoken("at nine oh five", "at 09:05")
        assertSpoken("at eight A M", "at 8:00 AM")
    }

    @Test
    fun `amounts of money name the currency after the number`() {
        assertSpoken("one dollar", "$1")
        assertSpoken("five dollars and fifty cents", "$5.50")
        assertSpoken("two pounds and one penny", "£2.01")
        assertSpoken("one point five billion dollars", "$1.5 billion")
        assertSpoken("three million euros", "€3M")
        assertSpoken("ten thousand dollars", "$10k")
    }

    @Test
    fun `letters attached to numbers stay in the text`() {
        assertSpoken("five G", "5G")
        assertSpoken("GPT four", "GPT4")
        assertSpoken("ten M", "10 M")
    }

    @Test
    fun `symbols, units and addresses are read as words`() {
        assertSpoken("fifty percent", "50%")
        assertSpoken("research and development", "research & development")
        assertSpoken("number one", "#1")
        assertSpoken("ninety kilometers per hour", "90 km/h")
        assertSpoken("example dot com slash news", "https://www.example.com/news")
        assertSpoken("version one point two point three", "version 1.2.3")
        assertSpoken("World War two", "World War II")
    }

    @Test
    fun `acronyms that look like words are spelled unless everything is in capitals`() {
        assertSpoken("the U S and I T firms", "the US and IT firms")
        assertSpoken("let us see it", "let us see it")
        assertSpoken("JOIN US", "JOIN US")
    }

    @Test
    fun `dots in initials and titles do not end a sentence`() {
        assertSpoken("the U S president", "the U.S. president")
        assertSpoken("in the U S.", "in the U.S.")
        assertSpoken("Dr Smith arrived.", "Dr. Smith arrived.")
        assertSpoken("Example Inc said so.", "Example Inc. said so.")
        assertSpoken("It belongs to Example Inc. They said so.", "It belongs to Example Inc. They said so.")
        assertSpoken("on Sept twelve", "on Sept. 12")
        assertSpoken("One. Two.", "One. Two.")
    }

    private fun assertSpoken(expected: String, text: String) =
        assertEquals(expected, EnglishSpokenForm.of(text).trim().replace(Regex("\\s+"), " "))
}
