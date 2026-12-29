package com.hiosdra.hreader.adapter.tts

import com.hiosdra.hreader.core.application.port.out.TtsSynthesis
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import java.text.BreakIterator
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

internal class TtsSynthesisMeter {
    private data class Sample(val words: Int, val nanos: Long)

    private val samples = ArrayDeque<Sample>()
    private var lastBackend: TtsSynthesisBackend? = null

    fun record(backend: TtsSynthesisBackend, text: String, language: String, nanos: Long): TtsSynthesis {
        if (backend != lastBackend) {
            samples.clear()
            lastBackend = backend
        }
        val words = speechWordCount(text, language)
        if (words > 0 && nanos > 0) {
            if (samples.size == WINDOW_SIZE) samples.removeFirst()
            samples.addLast(Sample(words, nanos))
        }
        val rate = if (samples.isEmpty()) null else {
            val minutes = samples.sumOf { it.nanos }.toDouble() / TimeUnit.MINUTES.toNanos(1)
            (samples.sumOf { it.words } / minutes).roundToInt()
        }
        return TtsSynthesis(backend, rate)
    }

    private companion object {
        const val WINDOW_SIZE = 5
    }
}

internal fun speechWordCount(text: String, language: String): Int {
    val boundaries = BreakIterator.getWordInstance(Locale.forLanguageTag(language)).apply { setText(text) }
    var start = boundaries.first()
    var count = 0
    var end = boundaries.next()
    while (end != BreakIterator.DONE) {
        if ((start until end).any { Character.isLetterOrDigit(text.codePointAt(it)) }) count++
        start = end
        end = boundaries.next()
    }
    return count
}
