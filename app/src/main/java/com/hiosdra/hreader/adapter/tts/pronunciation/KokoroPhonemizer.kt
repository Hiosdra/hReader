package com.hiosdra.hreader.adapter.tts.pronunciation

import com.hiosdra.hreader.adapter.tts.SherpaModelFiles
import java.io.File
import kotlin.math.abs

internal class KokoroPhonemizer(
    private val english: EnglishPronunciation,
    private val chinese: PronunciationLexicon,
    private val numbers: NumberWords,
    private val japanese: () -> JapanesePronunciation?,
    private val pronunciations: (String) -> LanguagePronunciation?
) {
    private val spokenForms = mutableMapOf<String, SpokenForm>()

    fun sentences(text: String, language: String = ENGLISH): List<String> {
        val punctuated = PUNCTUATION.entries.fold(text) { result, (from, to) -> result.replace(from, to) }
        val source = when (language) {
            in SpokenForm.languages -> spokenForms.getOrPut(language) { SpokenForm(language, numbers) }.of(punctuated)
            else -> EnglishSpokenForm.of(punctuated)
        }
        val pieces = PIECE.findAll(source).map(MatchResult::value).toList()
        val pronunciation = pronunciations(language)
        pronunciation?.prepare(pieces.filter { it.first().isLetter() && it.isSpokenIn(language) })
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

        pieces.forEachIndexed { index, piece ->
            val first = piece.first()
            if (isEnding && !first.isWhitespace() && !first.isLowerCase() && first !in SENTENCE_ENDS &&
                (first !in CLOSING || afterSpace)
            ) finish()
            when {
                first in SPOKEN_PUNCTUATION -> {
                    if (first in ATTACHED_TO_WORD) afterSpace = false
                    append(piece)
                    if (first in SENTENCE_ENDS) isEnding = true
                }
                first.isEastAsian() && language == JAPANESE -> append(japanese()?.of(piece).orEmpty())
                first.isEastAsian() -> append(chineseSounds(piece))
                first.isLetter() -> {
                    val native = pronunciation?.takeIf { piece.isSpokenIn(language) }
                    append(native?.of(piece, pieces.neighbour(index, -1), pieces.neighbour(index, 1)) ?: english.of(piece))
                }
                first != '\'' -> afterSpace = true
            }
        }
        finish()
        return sentences.filter { sentence -> sentence.any(Char::isLetter) }
            .fold(mutableListOf(), ::joinShort)
            .flatMap(::withinLimit)
    }

    private fun String.isSpokenIn(language: String): Boolean =
        !first().isEastAsian() && (language !in OTHER_SCRIPTS || first() >= FIRST_COMBINING_MARK)

    private fun List<String>.neighbour(index: Int, direction: Int): String? =
        getOrNull(index + 2 * direction)?.takeIf { this[index + direction].isBlank() && it.first().isLetter() }

    private fun chineseSounds(text: String): String = buildString {
        var index = 0
        while (index < text.length) {
            val word = chinese.longestMatch(text, index)
            word?.let(chinese::get)?.let(::append)
            index += word?.length ?: 1
        }
    }

    private fun withinLimit(sentence: String): List<String> {
        if (sentence.length <= MAX_SYMBOLS) return listOf(sentence)
        val pauses = (1 until sentence.length).filter { sentence[it] == ' ' }
        val middle = sentence.length / 2
        val clauses = pauses.filter { sentence[it - 1] in CLAUSE_ENDS && abs(middle - it) <= sentence.length / 4 }
        val split = clauses.ifEmpty { pauses }.minByOrNull { abs(middle - it) } ?: middle
        return withinLimit(sentence.take(split).trim()) + withinLimit(sentence.drop(split).trim())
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

    private fun Char.isEastAsian(): Boolean = this in '\u4e00'..'\u9fff' || this in '\u3040'..'\u30ff' || this in "々〇"

    companion object {
        private const val ENGLISH = "en"
        private const val JAPANESE = "ja"
        private const val FIRST_COMBINING_MARK = '\u0300'
        private val OTHER_SCRIPTS = setOf(JAPANESE, "hi")
        private const val SHORT_SENTENCE = 10
        private const val JOINED_SENTENCE = 48
        private const val SENTENCE_ENDS = ".!?…"
        private const val CLAUSE_ENDS = ".,!?;:…—"
        private const val MAX_SYMBOLS = 500
        private const val ATTACHED_TO_WORD = ".,!?;:)”"
        private const val OPENING = "(“"
        private const val CLOSING = "\")”"
        private const val SPOKEN_PUNCTUATION = ";:,.!?—…\"()“”"
        private val PIECE = Regex("""[\u3040-\u30ff\u4e00-\u9fff々〇]+|(?:(?![\u3040-\u30ff\u4e00-\u9fff々〇])[\p{L}\p{M}])+(?:'\p{L}+)*|\s+|.""")
        private val PUNCTUATION = mapOf(
            "，" to ",", "、" to ",", "；" to ";", "：" to ",", "。" to ".", "？" to "?", "！" to "!",
            "’" to "'", "..." to "…", " - " to ", ", "«" to "“", "»" to "”", "「" to "“", "」" to "”", "『" to "“", "』" to "”",
            "（" to "(", "）" to ")", "।" to ".", "・" to " "
        )

        fun open(root: File, files: SherpaModelFiles.Kokoro, numbers: NumberWords = IcuNumberWords()): KokoroPhonemizer {
            val lexicon = PronunciationLexicon(root.resolve(files.englishLexicon))
            val guesser = root.resolve(files.pronunciationModel)
            val model by lazy { GraphemeToPhonemeModel(guesser) }
            val multilingual = root.resolve(files.multilingualPronunciationModel)
            val multilingualModel by lazy { MultilingualPronunciationModel(multilingual) }
            val learned = LEARNED.mapValues { (_, learned) ->
                val (code, sounds) = learned
                LearnedPronunciation(code, sounds) { word, language -> multilingualModel.phonemes(word, language) }
            }
            val japaneseReadings = root.resolve(files.japaneseReadings)
            val japanese by lazy { JapanesePronunciation(PronunciationLexicon(japaneseReadings, separator = '\t')) }
            return KokoroPhonemizer(
                english = EnglishPronunciation(lexicon::get) { word -> if (guesser.isFile) model.phonemes(word) else null },
                chinese = PronunciationLexicon(root.resolve(files.chineseLexicon)),
                numbers = numbers,
                japanese = { if (japaneseReadings.isFile) japanese else null },
                pronunciations = { language ->
                    if (language == "es") SpanishPronunciation else learned[language]?.takeIf { multilingual.isFile }
                }
            )
        }

        private val LEARNED = mapOf(
            "fr" to ("fra" to FrenchSounds),
            "it" to ("ita" to ItalianSounds),
            "pt" to ("por-bz" to PortugueseSounds),
            "hi" to ("hin" to HindiSounds)
        )
    }
}
