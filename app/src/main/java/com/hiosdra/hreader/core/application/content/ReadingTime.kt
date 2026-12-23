package com.hiosdra.hreader.core.application.content

import org.jsoup.Jsoup

private const val WORDS_PER_MINUTE = 250
private const val CHARACTERS_PER_MINUTE = 500
private const val SHORTEST_CREDIBLE_FEED_MINUTES = 2
private val WORD = Regex("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*")
private val UNSPACED_SCRIPT = Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]")

fun readingMinutes(html: String): Int? {
    val text = Jsoup.parseBodyFragment(html).body().text()
    val characters = UNSPACED_SCRIPT.findAll(text).count()
    val words = WORD.findAll(UNSPACED_SCRIPT.replace(text, " ")).count()
    if (words + characters == 0) return null
    val minutes = words.toDouble() / WORDS_PER_MINUTE + characters.toDouble() / CHARACTERS_PER_MINUTE
    return kotlin.math.ceil(minutes).toInt()
}

fun credibleFeedMinutes(minutes: Int?): Int? = minutes?.takeIf { it >= SHORTEST_CREDIBLE_FEED_MINUTES }
