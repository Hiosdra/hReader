package com.hiosdra.hreader.adapter.tts.pronunciation

import java.io.File

internal class KokoroTokens(file: File) {
    private val ids = file.readLines().filter { it.length > 2 }.associate { line -> line.first() to line.drop(2).trim().toLong() }

    fun of(sentence: String): LongArray =
        longArrayOf(BOUNDARY) + sentence.mapNotNull(ids::get) + BOUNDARY

    private companion object {
        const val BOUNDARY = 0L
    }
}
