package com.hiosdra.hreader.adapter.tts.pronunciation

import android.icu.text.MessageFormat
import java.util.Locale

internal fun interface NumberWords {
    fun of(number: Number, language: String): String
}

internal class IcuNumberWords : NumberWords {
    private val formats = mutableMapOf<String, MessageFormat>()

    override fun of(number: Number, language: String): String = formats.getOrPut(language) {
        MessageFormat("{0,spellout}", Locale.forLanguageTag(language))
    }.format(arrayOf<Any>(number))
}
