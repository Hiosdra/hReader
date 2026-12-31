package com.hiosdra.hreader.adapter.tts.pronunciation

import java.io.File

internal class PronunciationLexicon(file: File, separator: Char = ' ') {
    private val separator = separator.code.toByte()
    private val content = file.readBytes()
    private val slots = IntArray(slotCount(content.count { it == LINE_END } + 1))
    private var longestWord = 0

    init {
        var start = 0
        while (start < content.size) {
            val end = content.indexOf(LINE_END, start)
            val wordEnd = content.indexOf(this.separator, start)
            if (wordEnd < end) add(start, wordEnd)
            start = end + 1
        }
    }

    operator fun get(word: String): String? {
        val key = word.toByteArray()
        val slot = slots[slotOf(key, 0, key.size)]
        if (slot == 0) return null
        val start = slot - 1 + key.size
        val end = content.indexOf(LINE_END, start)
        return String(content, start, end - start).filterNot(Char::isWhitespace)
    }

    operator fun contains(word: String): Boolean = get(word) != null

    fun longestMatch(text: String, start: Int): String? =
        (minOf(text.length - start, longestWord) downTo 1)
            .firstNotNullOfOrNull { length -> text.substring(start, start + length).takeIf(::contains) }

    private fun add(start: Int, end: Int) {
        val slot = slotOf(content, start, end)
        if (slots[slot] == 0) slots[slot] = start + 1
        var characters = 0
        for (i in start until end) if (content[i].toInt() and CONTINUATION_MASK != CONTINUATION) characters++
        longestWord = maxOf(longestWord, characters)
    }

    private fun slotOf(source: ByteArray, start: Int, end: Int): Int {
        var hash = 0
        for (i in start until end) hash = hash * 31 + source[i]
        hash *= HASH_MULTIPLIER
        var slot = (hash xor (hash ushr 15)) and (slots.size - 1)
        while (slots[slot] != 0 && !matches(slots[slot] - 1, source, start, end)) {
            slot = (slot + 1) and (slots.size - 1)
        }
        return slot
    }

    private fun matches(entry: Int, source: ByteArray, start: Int, end: Int): Boolean {
        val length = end - start
        if (entry + length >= content.size || content[entry + length] != separator) return false
        for (i in 0 until length) if (content[entry + i] != source[start + i]) return false
        return true
    }

    private companion object {
        const val LINE_END = '\n'.code.toByte()
        const val HASH_MULTIPLIER = -1640531527
        const val CONTINUATION_MASK = 0xC0
        const val CONTINUATION = 0x80

        fun slotCount(entries: Int): Int = Integer.highestOneBit(entries) * 4

        fun ByteArray.indexOf(value: Byte, from: Int): Int {
            var index = from
            while (index < size && this[index] != value) index++
            return index
        }
    }
}
