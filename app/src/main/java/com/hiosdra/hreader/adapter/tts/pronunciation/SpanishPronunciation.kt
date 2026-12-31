package com.hiosdra.hreader.adapter.tts.pronunciation

import java.util.Locale

internal object SpanishPronunciation : LanguagePronunciation {
    private val unstressed = (
        "de la el y en que los del se las a con por su como al o para sus entre lo sin desde hacia aunque tras hasta sobre " +
            "donde si e pero un le les nos me te mi tu ni u"
        ).split(' ').toSet()
    private val replacements = listOf(
        "méxic" to "méjic", "mexican" to "mejican", "texas" to "tejas", "texan" to "tejan", "oaxac" to "oajac"
    )
    private val SOFT = mapOf('b' to "β", 'd' to "ð", 'ɡ' to "ɣ")
    private const val STRONG = "aeoáéíóú"
    private const val ACCENTED = "áéíóú"
    private const val WEAK = "iuü"
    private const val VOWEL_LETTERS = STRONG + WEAK

    override fun of(word: String, previous: String?, next: String?): String {
        val letters = word.lowercase(Locale.ROOT).replaceAll(replacements)
        if (letters == "y") return "i"
        val sounds = sounds(letters)
        val stressed = if (letters in unstressed) sounds else sounds.stressedFromEnd(stressedVowel(letters, sounds))
        val linked = if (previous == null || previous.last() in "nmNM") stressed else stressed.softened()
        return linked.withDiphthongs()
    }

    private fun String.softened(): String = (SOFT[first()] ?: return this) + drop(1)

    private fun stressedVowel(letters: String, sounds: String): Int {
        val accent = letters.indexOfLast { it in ACCENTED }
        return when {
            accent >= 0 -> sounds(letters.substring(accent)).vowelPositions().size.coerceAtLeast(1)
            letters.last() in "aeiouns" && sounds.vowelPositions().size > 1 -> 2
            else -> 1
        }
    }

    private fun sounds(word: String): String = buildString {
        var index = 0
        while (index < word.length) {
            val pair = word.substring(index, minOf(index + 2, word.length))
            val next = word.getOrNull(index + 1)
            val joined = when {
                pair == "ch" -> "ʧ"
                pair == "ll" -> "ʎ"
                pair == "rr" -> "r"
                pair == "sh" -> "ʃ"
                pair == "qu" -> "k"
                pair == "ph" -> "f"
                pair == "gu" && word.getOrNull(index + 2).isFront() -> voiced(word, index, 'ɡ', 'ɣ')
                pair == "gü" -> "${voiced(word, index, 'ɡ', 'ɣ')}w"
                else -> null
            }
            append(joined ?: sound(word, index, next))
            index += if (joined == null) 1 else 2
        }
    }

    private fun sound(word: String, index: Int, next: Char?): String = when (val letter = word[index]) {
        in VOWEL_LETTERS -> vowel(word, index)
        'b', 'v' -> voiced(word, index, 'b', 'β')
        'c' -> if (next.isFront()) "θ" else "k"
        'd' -> voiced(word, index, 'd', 'ð')
        'g' -> if (next.isFront()) "x" else voiced(word, index, 'ɡ', 'ɣ')
        'h' -> ""
        'j' -> "x"
        'n' -> nasal(word, index)
        'ñ' -> "ɲ"
        'q' -> "k"
        'r' -> if (index == 0 || word[index - 1] in "nls") "r" else "ɾ"
        'x' -> if (index == 0) "s" else "ks"
        'y' -> if (next == null || next !in VOWEL_LETTERS) "j" else "ʝ"
        'z' -> "θ"
        else -> letter.toString().withoutAccent()
    }

    private fun nasal(word: String, index: Int): String {
        val next = word.getOrNull(index + 1) ?: return "n"
        return when {
            next in "kqj" -> "ŋ"
            next in "cg" -> if (next == 'g' || !word.getOrNull(index + 2).isFront()) "ŋ" else "n"
            next in "vb" -> "m"
            else -> "n"
        }
    }

    private fun vowel(word: String, index: Int): String {
        val letter = word[index]
        val previous = word.getOrNull(index - 1)
        val next = word.getOrNull(index + 1)
        val beforeVowel = next != null && next in VOWEL_LETTERS
        val afterStrongVowel = previous != null && previous in STRONG
        return when {
            letter !in WEAK -> letter.toString().withoutAccent()
            !beforeVowel && !afterStrongVowel -> letter.toString().withoutAccent()
            letter == 'i' -> "j"
            else -> "w"
        }
    }

    private fun voiced(word: String, index: Int, stop: Char, soft: Char): String {
        val previous = word.getOrNull(index - 1)
        val isStop = previous == null || previous in "nm" || previous == 'l' && stop == 'd'
        return (if (isStop) stop else soft).toString()
    }

    private fun Char?.isFront(): Boolean = this != null && this in "eiéí"
}
