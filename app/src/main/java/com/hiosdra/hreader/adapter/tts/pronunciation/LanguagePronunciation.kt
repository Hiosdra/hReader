package com.hiosdra.hreader.adapter.tts.pronunciation

import java.text.Normalizer
import java.util.Locale
import java.util.stream.Collectors

internal interface LanguagePronunciation {
    fun prepare(words: List<String>) = Unit

    fun of(word: String, previous: String?, next: String?): String
}

internal class LearnedPronunciation(
    private val language: String,
    private val sounds: LanguageSounds,
    private val guess: (word: String, language: String) -> String
) : LanguagePronunciation {
    private val known = object : LinkedHashMap<String, String>(CACHED_WORDS, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, String>): Boolean = size > CACHED_WORDS
    }

    override fun prepare(words: List<String>) {
        val unknown = words.map { it.lowercase(Locale.ROOT) }.distinct().filterNot(known::containsKey)
        val pronounced = unknown.parallelStream().map { it to spoken(it) }.collect(Collectors.toList())
        pronounced.forEach { (word, sounds) -> known[word] = sounds }
    }

    override fun of(word: String, previous: String?, next: String?): String {
        val lowercase = word.lowercase(Locale.ROOT)
        val spoken = known.getOrPut(lowercase) { spoken(lowercase) }
        return next?.lowercase(Locale.ROOT)?.let { sounds.linked(lowercase, spoken, it) } ?: spoken
    }

    private fun spoken(word: String): String {
        sounds.common[word]?.let { return it }
        val elided = word.substringBefore('\'', "")
        val rest = word.substringAfter('\'')
        val prefix = sounds.elisions[elided]
        if (prefix != null && rest.isNotEmpty()) return prefix + spoken(rest)
        return sounds.spoken(word, plain(guess(word, language)))
    }

    private fun plain(sounds: String): String = Normalizer.normalize(sounds, Normalizer.Form.NFD)
        .replace("c\u0327", "ç")
        .replace('g', 'ɡ')
        .filterNot { it in IGNORED }

    private companion object {
        const val CACHED_WORDS = 2_000
        const val LOAD_FACTOR = 0.75f
        const val IGNORED = "\u0361\u032a\u0308\u031e\u032f\u031a\u0329.ˈˌʼ"
    }
}

internal interface LanguageSounds {
    val common: Map<String, String>
    val elisions: Map<String, String> get() = emptyMap()

    fun spoken(word: String, sounds: String): String

    fun linked(word: String, spoken: String, next: String): String = spoken
}

internal fun String.pronounced(): Map<String, String> =
    split(' ').associate { entry -> entry.substringBefore('=') to entry.substringAfter('=') }
