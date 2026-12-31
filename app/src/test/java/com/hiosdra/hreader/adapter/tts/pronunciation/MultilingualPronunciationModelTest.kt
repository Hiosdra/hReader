package com.hiosdra.hreader.adapter.tts.pronunciation

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class MultilingualPronunciationModelTest {
    private val model = MultilingualPronunciationModel(
        File(checkNotNull(javaClass.getResource("/pronunciation/tiny-multilingual-model.bin")).toURI()),
        encoderBlocks = 1,
        decoderBlocks = 1,
        heads = 2
    )

    @Test
    fun `gives the same sounds as the reference implementation`() {
        val expected = mapOf(
            ("chat" to "fra") to "ʃa",
            ("chien" to "fra") to "ʃjɛ\u0303",
            ("chi" to "ita") to "ki",
            ("ciao" to "ita") to "t͡ʃao",
            ("são" to "por-bz") to "sɐ\u0303w\u0303",
            ("नाम" to "hin") to "n̪äːm",
            ("chat" to "ita") to "ki"
        )
        assertEquals(expected, expected.mapValues { (word, _) -> model.phonemes(word.first, word.second) })
    }
}
