package com.hiosdra.hreader.adapter.tts.pronunciation

import java.math.BigDecimal

internal class SpokenForm(private val language: String, private val numberWords: NumberWords) {
    private val words = checkNotNull(WORDS[language])
    private val separatesWithDot = language !in DOT_DECIMALS
    private val letterNames = LETTERS[language]?.split(' ')

    fun of(text: String): String {
        val withoutAddress = WEB_ADDRESS.replace(text, "")
        val withTime = TIME.replace(withoutAddress, "$1 $2")
        val withNumbers = NUMBER.replace(withTime) { match ->
            val (before, digits, after) = match.destructured
            val spoken = value(digits)?.let { numberWords.of(it, language) }?.replace(SOFT_HYPHEN, "")?.replace("・", "点") ?: digits
            val unit = before.ifEmpty { after }.trim().firstOrNull()?.let(words::get)
            val space = if (language == JAPANESE) "" else " "
            listOfNotNull(space, spoken, unit?.let { "$space$it" }, space).joinToString("")
        }
        val withLetters = if (withNumbers.any(Char::isLowerCase)) spelled(withNumbers) else withNumbers
        return buildString {
            withLetters.forEach { symbol -> words[symbol]?.let { append(" $it ") } ?: append(symbol) }
        }
    }

    private fun value(digits: String): Number? {
        val ascii = digits.map { if (it.isDigit()) '0' + Character.digit(it, DECIMAL) else it }.joinToString("")
            .filterNot(Char::isWhitespace)
        val grouping = if (separatesWithDot) '.' else ','
        val decimal = if (separatesWithDot) ',' else '.'
        val plain = when {
            GROUPED.getValue(grouping).matches(ascii) -> ascii.filterNot { it == grouping }.replace(decimal, '.')
            else -> ascii.replace(',', '.')
        }
        if (plain.length > MAX_DIGITS) return null
        return if ('.' in plain) plain.toBigDecimalOrNull()?.let(BigDecimal::toDouble) else plain.toLongOrNull()
    }

    private fun spelled(text: String): String {
        val names = letterNames ?: return text
        return ACRONYM.replace(text) { match ->
            val acronym = match.value
            val isSpelled = acronym.length <= SHORT_ACRONYM || acronym.none { it in "AEIOU" }
            if (isSpelled) acronym.map { names[it - 'A'] }.joinToString(" ") else acronym
        }
    }

    companion object {
        private const val JAPANESE = "ja"
        private const val DECIMAL = 10
        private const val MAX_DIGITS = 15
        private const val SHORT_ACRONYM = 2
        private const val SOFT_HYPHEN = "\u00ad"
        private val DOT_DECIMALS = setOf("hi", "ja")
        private val WEB_ADDRESS = Regex("""(?i)\bhttps?://(?:www\.)?""")
        private val TIME = Regex("""(?<![\d:])([01]?\d|2[0-3])[:h]([0-5]\d)(?![\d:])""")
        private val NUMBER = Regex(
            """([$€£]\s?)?(\p{Nd}{1,3}(?:[  \u202f]\p{Nd}{3})+(?:[.,]\p{Nd}+)?|\p{Nd}+(?:[.,]\p{Nd}+)*)(\s?[$€£%])?"""
        )
        private val ACRONYM = Regex("""(?<![\p{L}\d])[A-Z]{2,5}(?![\p{L}\d])""")
        private val GROUPED = listOf('.', ',').associateWith { mark ->
            val decimal = if (mark == '.') ',' else '.'
            Regex("""\d{1,3}(?:\$mark\d{2,3})+(?:\$decimal\d+)?""")
        }
        private val WORDS = mapOf(
            "es" to listOf("por ciento", "euros", "dólares", "libras", "y", "más"),
            "fr" to listOf("pour cent", "euros", "dollars", "livres", "et", "plus"),
            "it" to listOf("per cento", "euro", "dollari", "sterline", "e", "più"),
            "pt" to listOf("por cento", "euros", "dólares", "libras", "e", "mais"),
            "hi" to listOf("प्रतिशत", "यूरो", "डॉलर", "पाउंड", "और", "प्लस"),
            "ja" to listOf("パーセント", "ユーロ", "ドル", "ポンド", "アンド", "プラス")
        ).mapValues { (_, words) -> "%€$£&+".toList().zip(words).toMap() }
        private val LETTERS = mapOf(
            "es" to "a be ce de e efe ge hache i jota ca ele eme ene o pe cu erre ese te u uve uvedoble equis iegriega zeta",
            "fr" to "a bé cé dé euh effe gé hache i gi ka elle emme enne o pé ku erre esse té u vé doublevé ixe igrec zède",
            "it" to "a bi ci di e effe gi acca i ilunga cappa elle emme enne o pi cu erre esse ti u vu doppiavu ics ipsilon zeta",
            "pt" to "á bê cê dê é efe gê agá i jota cá ele eme ene ó pê quê erre esse tê u vê dáblio xis ípsilon zê"
        )
        val languages: Set<String> = WORDS.keys
    }
}
