package com.hiosdra.hreader.adapter.tts.pronunciation

internal object EnglishNumbers {
    private val small = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"
    )
    private val tens = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    private val scales = listOf("", " thousand", " million", " billion", " trillion")
    private val irregularOrdinals = mapOf(
        "one" to "first", "two" to "second", "three" to "third", "five" to "fifth", "eight" to "eighth",
        "nine" to "ninth", "twelve" to "twelfth"
    )
    private const val MAX_DIGITS = 15

    fun cardinal(digits: String): String {
        if (digits.length > MAX_DIGITS || digits.length > 1 && digits.startsWith('0')) return spelled(digits)
        val value = digits.toLong()
        if (value == 0L) return small[0]
        return digits.reversed().chunked(3)
            .mapIndexed { index, group -> group.reversed().toInt() to scales[index] }
            .filter { (group, _) -> group > 0 }
            .reversed()
            .joinToString(" ") { (group, scale) -> belowThousand(group) + scale }
    }

    fun spelled(digits: String): String = digits.map { small[it.digitToInt()] }.joinToString(" ")

    fun ordinal(digits: String): String = cardinal(digits).replaceLastWord { word ->
        irregularOrdinals[word] ?: if (word.endsWith('y')) word.dropLast(1) + "ieth" else word + "th"
    }

    fun isYear(digits: String): Boolean =
        digits.length == 4 && (digits.toInt() in 1100..1999 || digits.toInt() in 2010..2099)

    fun year(digits: String): String {
        val century = belowHundred(digits.take(2).toInt())
        val rest = digits.drop(2).toInt()
        return when {
            rest == 0 -> "$century hundred"
            rest < 10 -> "$century oh ${small[rest]}"
            else -> "$century ${belowHundred(rest)}"
        }
    }

    fun plural(words: String): String = words.replaceLastWord { word ->
        when {
            word.endsWith('y') -> word.dropLast(1) + "ies"
            word.endsWith('x') -> word + "es"
            else -> word + "s"
        }
    }

    private fun belowThousand(value: Int): String = listOfNotNull(
        (value / 100).takeIf { it > 0 }?.let { "${small[it]} hundred" },
        (value % 100).takeIf { it > 0 }?.let(::belowHundred)
    ).joinToString(" ")

    private fun belowHundred(value: Int): String = when {
        value < 20 -> small[value]
        value % 10 == 0 -> tens[value / 10]
        else -> "${tens[value / 10]} ${small[value % 10]}"
    }

    private fun String.replaceLastWord(transform: (String) -> String): String {
        val start = lastIndexOf(' ') + 1
        return substring(0, start) + transform(substring(start))
    }
}
