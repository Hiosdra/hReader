package com.hiosdra.hreader.adapter.tts.pronunciation

import java.text.Normalizer

internal const val STRESS = 'ˈ'
private const val VOWELS = "aeiouɛɔəɪʊʌɐæœøyɑ"
private const val SECOND_HALVES = "jw"

internal fun String.vowelPositions(): List<Int> = indices.filter { this[it] in VOWELS }

internal fun String.stressedFromEnd(vowel: Int): String {
    val vowels = vowelPositions()
    if (vowels.isEmpty()) return this
    val position = vowels[(vowels.size - vowel).coerceIn(vowels.indices)]
    return StringBuilder(this).insert(position, STRESS).toString()
}

internal fun String.withoutAccent(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).filter { it.category != CharCategory.NON_SPACING_MARK }

internal fun String.replaceAll(replacements: List<Pair<String, String>>): String =
    replacements.fold(this) { result, (from, to) -> result.replace(from, to) }

internal fun String.withDiphthongs(): String = buildString {
    val source = this@withDiphthongs
    var index = 0
    while (index < source.length) {
        val symbol = source[index]
        val glide = source.getOrNull(index + 1)?.takeIf { it in SECOND_HALVES }
        val isDiphthong = glide != null && symbol in VOWELS && source.getOrNull(index + 2).let { it == null || it !in VOWELS && it != STRESS }
        if (isDiphthong) {
            append(DIPHTHONGS["$symbol$glide"] ?: "$symbol${if (glide == 'j') 'ɪ' else 'ʊ'}")
            index += 2
        } else {
            append(symbol)
            index++
        }
    }
}

private val DIPHTHONGS = mapOf("aj" to "I", "aw" to "W", "ej" to "A", "ow" to "O", "ɔj" to "Y")
