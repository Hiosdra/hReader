package com.hiosdra.hreader.adapter.tts.pronunciation

import java.text.Normalizer
import java.util.Locale

internal class EnglishPronunciation(
    private val lexicon: (String) -> String?,
    private val guess: (String) -> String?
) {
    private val guesses = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, String>?): Boolean = size > MAX_GUESSES
    }

    fun of(word: String): String {
        lexicon(word.lowercase(Locale.ROOT))?.let { return it }
        val plain = word.withoutAccents()
        if (plain.none { it.lowercaseChar() in 'a'..'z' }) return ""
        possessive(plain)?.let { return it }
        val isCapitals = plain.length > 1 && plain.dropLastWhile { it == 's' }.all(Char::isUpperCase)
        if (plain.length > MAX_SPELLED_FIRST) known(plain.lowercase(Locale.ROOT))?.let { return it }
        return when {
            isCapitals && isSpelled(plain.filter(Char::isUpperCase)) -> acronym(plain)
            plain.none { it.lowercaseChar() in VOWELS } -> spelled(plain)
            else -> known(plain.lowercase(Locale.ROOT)) ?: compound(plain) ?: guessed(plain.lowercase(Locale.ROOT))
        }
    }

    private fun known(word: String): String? = lexicon(word) ?: plural(word) ?: past(word) ?: continuous(word)

    private fun possessive(word: String): String? =
        word.takeIf { it.endsWith("'s", ignoreCase = true) && it.length > 2 }?.dropLast(2)?.let { withPluralSound(of(it)) }

    private fun plural(word: String): String? {
        if (word.length < 3 || !word.endsWith('s') || word.endsWith("ss")) return null
        val stem = lexicon(word.dropLast(1))
            ?: word.takeIf { it.endsWith("ies") }?.let { lexicon(it.dropLast(3) + "y") }
            ?: word.takeIf { it.endsWith("es") }?.let { lexicon(it.dropLast(2)) }
        return stem?.let(::withPluralSound)
    }

    private fun past(word: String): String? {
        if (word.length < 4 || !word.endsWith("ed")) return null
        val base = word.dropLast(2)
        val stem = lexicon(word.dropLast(1))
            ?: lexicon(base)
            ?: base.takeIf { it.endsWith('i') }?.let { lexicon(it.dropLast(1) + "y") }
            ?: base.withoutDoubledEnding()?.let(lexicon)
        return stem?.let(::withPastSound)
    }

    private fun continuous(word: String): String? {
        if (word.length < 5 || !word.endsWith("ing")) return null
        val base = word.dropLast(3)
        val stem = lexicon(base) ?: lexicon(base + "e") ?: base.withoutDoubledEnding()?.let(lexicon) ?: return null
        return stem.withSoftenedT() + "ɪŋ"
    }

    private fun withPluralSound(stem: String): String = when (stem.lastOrNull()) {
        null -> ""
        in "ptkfθ" -> stem + "s"
        in "szʃʒʧʤ" -> stem + "ᵻz"
        else -> stem + "z"
    }

    private fun withPastSound(stem: String): String = when (stem.lastOrNull()) {
        null -> ""
        in "pkfθʃsʧ" -> stem + "t"
        in "td" -> stem.withSoftenedT() + "ᵻd"
        else -> stem + "d"
    }

    private fun String.withSoftenedT(): String =
        if (length > 1 && last() == 't' && this[lastIndex - 1] in SOUNDS_SOFTENING_T) dropLast(1) + "ɾ" else this

    private fun String.withoutDoubledEnding(): String? =
        takeIf { length > 2 && last() == this[lastIndex - 1] && last() !in VOWELS }?.dropLast(1)

    private fun isSpelled(capitals: String): Boolean {
        if (capitals.length < 4) return true
        val vowels = capitals.count { it.lowercaseChar() in VOWELS }
        return capitals.length <= MAX_ACRONYM && (vowels * 5 < capitals.length * 2 || CONSONANT_CLUSTER in capitals)
    }

    private fun acronym(word: String): String {
        val letters = spelled(word.filter(Char::isUpperCase))
        return if (word.last() == 's') withPluralSound(letters) else letters
    }

    private fun spelled(letters: String): String {
        val names = letters.lowercase(Locale.ROOT).mapNotNull { letter -> lexicon(letter.toString())?.withStress() }
        val beginning = names.dropLast(1).joinToString("").replace(PRIMARY_STRESS, SECONDARY_STRESS)
        return beginning + names.lastOrNull().orEmpty()
    }

    private fun String.withStress(): String = if (PRIMARY_STRESS in this) this else PRIMARY_STRESS + this

    private fun compound(word: String): String? {
        val parts = word.split(CASE_CHANGE)
        if (parts.size < 2 || word.startsWith("Mc") || word.startsWith("Mac")) return null
        return of(parts.first()) + parts.drop(1).joinToString("", transform = ::of)
            .replace(PRIMARY_STRESS, SECONDARY_STRESS)
    }

    private fun guessed(word: String): String = guesses[word]
        ?: guess(word)?.also { guesses[word] = it }
        ?: spelled(word)

    private fun String.withoutAccents(): String =
        Normalizer.normalize(map { UNDECOMPOSED[it] ?: it.toString() }.joinToString(""), Normalizer.Form.NFD)
            .replace(ACCENTS, "")

    private companion object {
        const val MAX_GUESSES = 512
        const val MAX_ACRONYM = 6
        const val MAX_SPELLED_FIRST = 4
        const val VOWELS = "aeiouy"
        const val SOUNDS_SOFTENING_T = "AIOWYiuæɑəɛɪɹʊʌ"
        const val PRIMARY_STRESS = 'ˈ'
        const val SECONDARY_STRESS = 'ˌ'
        val ACCENTS = Regex("""\p{M}+""")
        val CASE_CHANGE = Regex("""(?<=\p{Ll})(?=\p{Lu})|(?<=\p{Lu})(?=\p{Lu}\p{Ll})""")
        val CONSONANT_CLUSTER = Regex("(?i)[^aeiouy]{3}")
        val UNDECOMPOSED = mapOf(
            'ł' to "l", 'Ł' to "L", 'ø' to "o", 'Ø' to "O", 'đ' to "d", 'Đ' to "D", 'ß' to "ss",
            'æ' to "ae", 'Æ' to "Ae", 'œ' to "oe", 'Œ' to "Oe", 'ı' to "i", 'þ' to "th", 'Þ' to "Th", 'ð' to "th"
        )
    }
}
