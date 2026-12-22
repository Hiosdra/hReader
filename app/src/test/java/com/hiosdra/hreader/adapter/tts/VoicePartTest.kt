package com.hiosdra.hreader.adapter.tts

import com.hiosdra.hreader.core.application.port.out.SpokenSection
import com.hiosdra.hreader.core.application.tts.TtsModel
import org.junit.Assert.assertEquals
import org.junit.Test

class VoicePartTest {
    private val sections = listOf(
        SpokenSection("Dla Ciebie.", "pl"),
        SpokenSection("Polska wiadomość."),
        SpokenSection("English story."),
        SpokenSection("Another English story.")
    )
    private val text = TtsTextProcessor.fromSections(sections) { if ("English" in it) "en" else "pl" }

    @Test
    fun everySectionKeepsItsOwnLanguageAndPause() {
        assertEquals(listOf("pl", "pl", "en", "en"), text.chunks.map { it.language })
        assertEquals(listOf(0, 1, 2, 3), text.chunks.map { it.paragraphIndex })
        assertEquals(
            listOf(TtsChunkBoundary.START) + List(3) { TtsChunkBoundary.SECTION },
            text.chunks.map { it.boundaryBefore }
        )
    }

    @Test
    fun voicesChangeOnlyWhereTheModelDoes() {
        val parts = voiceParts(text.chunks) {
            if (it == "pl") TtsModel.COQUI_PL_MAI_FEMALE else TtsModel.KOKORO
        }
        assertEquals(listOf(TtsModel.COQUI_PL_MAI_FEMALE, TtsModel.KOKORO), parts.map { it.model })
        assertEquals(text.chunks.map { it.language }, parts.flatMap { it.chunks }.map { it.language })
        val shared = voiceParts(text.chunks) { TtsModel.SUPERTONIC }.single()
        assertEquals(listOf("pl", "pl", "en", "en"), shared.chunks.map { it.language })
    }

    @Test
    fun segmentsStopAtTheEndOfAPart() {
        val segments = TtsSpeechSegmenter.segments(text.chunks, 0, 2).toList()
        assertEquals(setOf(0, 1), segments.map { it.chunkIndex }.toSet())
        assertEquals(TtsChunkBoundary.SECTION.pauseBeforeMillis, segments.last().trailingSilenceMillis)
    }
}
