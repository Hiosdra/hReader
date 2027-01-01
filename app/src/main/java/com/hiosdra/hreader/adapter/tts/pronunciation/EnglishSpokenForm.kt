package com.hiosdra.hreader.adapter.tts.pronunciation

internal object EnglishSpokenForm {
    private val webAddress = Regex("""(?i)\bhttps?://(?:www\.)?""")
    private val initials = Regex("""(?<![\p{L}\d.])(?:\p{L}\.){2,}(\s*$)?""")
    private val titles = Regex("""\b(Mr|Mrs|Ms|Dr|Prof|St)\.(?=\s)|\b(Jan|Feb|Aug|Sept|Oct|Nov|Dec)\.(?=\s+\d)|""" +
            """\b(Inc|Corp|Co|Ltd|etc)\.(?=\s+\p{Ll})""")
    private val dotBeforeName = Regex("""(?<=[\p{L}\d])\.(?=\p{Ll})""")
    private val time = Regex("""(?<![\d:])([01]?\d|2[0-3]):([0-5]\d)(?![\d:])""")
    private val version = Regex("""\d+(?:\.\d+){2,}""")
    private val number = Regex(
        """([$€£])?(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d+))?""" +
            """(?:(st|nd|rd|th|'?s)(?!\p{L})|\s?(million|billion|trillion|thousand|bn|[MBTKk])(?!\p{L}))?"""
    )
    private val minus = Regex("""(?<=^|\s)-(?=[$€£]?\d)""")
    private val numberSign = Regex("""#(?=\d)""")
    private val acronymsLikeWords = Regex("""\b(?:US|IT|WHO|UN|ID|AM|PM)\b""")
    private val symbols = mapOf(
        '%' to "percent", '&' to "and", '+' to "plus", '=' to "equals", '@' to "at", '/' to "slash",
        '°' to "degrees", '×' to "times", '#' to "hash", '$' to "dollars", '€' to "euros", '£' to "pounds"
    )
    private val currencies = mapOf(
        "$" to Currency("dollar", "cent"),
        "€" to Currency("euro", "cent"),
        "£" to Currency("pound", "penny")
    )
    private val shortScales = mapOf(
        "K" to "thousand", "k" to "thousand", "M" to "million", "B" to "billion", "bn" to "billion", "T" to "trillion"
    )
    private val abbreviations = listOf(
        Regex("""\bkm/h\b""") to "kilometers per hour",
        Regex("""\bkm\b""") to "kilometers",
        Regex("""\bkg\b""") to "kilograms",
        Regex("""\bcm\b""") to "centimeters",
        Regex("""\bmm\b""") to "millimeters",
        Regex("""\bmph\b""") to "miles per hour",
        Regex("""\bft\b""") to "feet",
        Regex("""\blbs?\b""") to "pounds",
        Regex("""\bvs\b\.?""") to "versus",
        Regex("""\bIII\b""") to "three",
        Regex("""\bII\b""") to "two"
    )

    fun of(text: String): String {
        var spoken = webAddress.replace(text, "")
        spoken = initials.replace(spoken, ::withoutDots)
        spoken = titles.replace(spoken) { match -> match.value.dropLast(1) }
        spoken = time.replace(spoken, ::clock)
        spoken = version.replace(spoken, ::versionNumber)
        spoken = minus.replace(spoken, "minus ")
        spoken = numberSign.replace(spoken, "number ")
        spoken = number.replace(spoken, ::amount)
        spoken = dotBeforeName.replace(spoken, " dot ")
        abbreviations.forEach { (pattern, words) -> spoken = pattern.replace(spoken, words) }
        if (spoken.any(Char::isLowerCase)) {
            spoken = acronymsLikeWords.replace(spoken) { match -> match.value.toList().joinToString(" ") }
        }
        return buildString {
            spoken.forEach { character -> symbols[character]?.let { append(" $it ") } ?: append(character) }
        }
    }

    private fun withoutDots(match: MatchResult): String {
        val letters = match.value.filter(Char::isLetter).uppercase().toList().joinToString(" ")
        return if (match.groups[1] == null) letters else "$letters."
    }

    private fun versionNumber(match: MatchResult): String =
        match.value.split('.').joinToString(" point ", prefix = " ", postfix = " ", transform = EnglishNumbers::cardinal)

    private fun clock(match: MatchResult): String {
        val (hour, minutes) = match.destructured
        val spokenMinutes = when {
            minutes == "00" -> ""
            minutes.startsWith('0') -> " oh ${EnglishNumbers.cardinal(minutes.drop(1))}"
            else -> " ${EnglishNumbers.cardinal(minutes)}"
        }
        return EnglishNumbers.cardinal(hour.toInt().toString()) + spokenMinutes
    }

    private fun amount(match: MatchResult): String {
        val (sign, grouped, fraction, ending, scale) = match.destructured
        val digits = grouped.replace(",", "")
        val currency = currencies[sign]
        val spokenScale = shortScales[scale]?.takeIf { currency != null || scale == "bn" }
            ?: scale.takeIf { it.length > 2 }
        val unusedScale = if (spokenScale == null) scale else ""
        val whole = when {
            currency == null && fraction.isEmpty() && spokenScale == null &&
                grouped == digits && EnglishNumbers.isYear(digits) -> EnglishNumbers.year(digits)
            else -> EnglishNumbers.cardinal(digits)
        }
        val spoken = when {
            ending.endsWith("s") -> EnglishNumbers.plural(whole)
            ending.isNotEmpty() -> EnglishNumbers.ordinal(digits)
            currency != null && spokenScale == null && fraction.length == 2 ->
                currency.amount(digits, whole, fraction)
            else -> listOfNotNull(
                whole,
                fraction.takeIf(String::isNotEmpty)?.let { "point ${EnglishNumbers.spelled(it)}" },
                spokenScale,
                currency?.major(if (spokenScale == null && fraction.isEmpty()) digits else "")
            ).joinToString(" ")
        }
        return " $spoken $unusedScale"
    }

    private class Currency(private val unit: String, private val part: String) {
        fun major(digits: String): String = if (digits == "1") unit else "${unit}s"

        fun amount(digits: String, whole: String, cents: String): String {
            val main = "$whole ${major(digits)}"
            if (cents == "00") return main
            val count = cents.toInt().toString()
            val minor = when {
                count == "1" -> part
                part == "penny" -> "pence"
                else -> "${part}s"
            }
            return "$main and ${EnglishNumbers.cardinal(count)} $minor"
        }
    }
}
