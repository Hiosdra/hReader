package com.hiosdra.hreader.adapter.tts.pronunciation

import com.hiosdra.hreader.adapter.tts.SherpaModelFiles
import java.io.File

internal class KokoroPhonemizer(
    private val english: EnglishPronunciation,
    private val chinese: PronunciationLexicon
) {
    fun sentences(text: String): List<String> {
        val source = EnglishSpokenForm.of(PUNCTUATION.entries.fold(text) { result, (from, to) -> result.replace(from, to) })
        val sentences = mutableListOf<String>()
        val current = StringBuilder()
        var afterSpace = false
        var isEnding = false

        fun append(sound: String) {
            if (sound.isEmpty()) return
            if (afterSpace && current.isNotEmpty() && current.last() !in OPENING) current.append(' ')
            current.append(sound)
            afterSpace = false
        }

        fun finish() {
            sentences += current.toString()
            current.clear()
            isEnding = false
        }

        PIECE.findAll(source).forEach { match ->
            val piece = match.value
            val first = piece.first()
            if (isEnding && !first.isWhitespace() && first !in SENTENCE_ENDS && (first !in CLOSING || afterSpace)) finish()
            when {
                first in SPOKEN_PUNCTUATION -> {
                    if (first in ATTACHED_TO_WORD) afterSpace = false
                    append(piece)
                    if (first in SENTENCE_ENDS) isEnding = true
                }
                first.isChinese() -> append(chineseSounds(piece))
                first.isLetter() -> append(english.of(piece))
                first != '\'' -> afterSpace = true
            }
        }
        finish()
        return sentences.filter { sentence -> sentence.any(Char::isLetter) }.fold(mutableListOf(), ::joinShort)
    }

    private fun chineseSounds(text: String): String = buildString {
        var index = 0
        while (index < text.length) {
            val word = chinese.longestMatch(text, index)
            word?.let(chinese::get)?.let(::append)
            index += word?.length ?: 1
        }
    }

    private fun joinShort(sentences: MutableList<String>, sentence: String): MutableList<String> {
        val previous = sentences.lastOrNull()
        if (previous != null && sentence.length <= SHORT_SENTENCE && previous.length + sentence.length < JOINED_SENTENCE) {
            sentences[sentences.lastIndex] = "$previous $sentence"
        } else {
            sentences += sentence
        }
        return sentences
    }

    private fun Char.isChinese(): Boolean = this in '\u4e00'..'\u9fff'

    companion object {
        private const val SHORT_SENTENCE = 10
        private const val JOINED_SENTENCE = 48
        private const val SENTENCE_ENDS = ".!?;…"
        private const val ATTACHED_TO_WORD = ".,!?;:)”"
        private const val OPENING = "(“"
        private const val CLOSING = "\")”"
        private const val SPOKEN_PUNCTUATION = ";:,.!?—…\"()“”"
        private val PIECE = Regex("""[\u4e00-\u9fff]+|(?:(?![\u4e00-\u9fff])[\p{L}\p{M}])+(?:'\p{L}+)*|\s+|.""")
        private val PUNCTUATION = mapOf(
            "，" to ",", "、" to ",", "；" to ";", "：" to ",", "。" to ".", "？" to "?", "！" to "!",
            "’" to "'", "..." to "…", " - " to ", "
        )

        fun open(root: File, files: SherpaModelFiles.Kokoro): KokoroPhonemizer {
            val lexicon = PronunciationLexicon(root.resolve(files.englishLexicon))
            val guesser = root.resolve(files.pronunciationModel)
            val model by lazy { GraphemeToPhonemeModel(guesser) }
            return KokoroPhonemizer(
                english = EnglishPronunciation(lexicon::get) { word -> if (guesser.isFile) model.phonemes(word) else null },
                chinese = PronunciationLexicon(root.resolve(files.chineseLexicon))
            )
        }
    }
}
