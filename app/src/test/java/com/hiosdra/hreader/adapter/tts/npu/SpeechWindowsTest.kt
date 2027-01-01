package com.hiosdra.hreader.adapter.tts.npu

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpeechWindowsTest {
    private val frameSize = 600

    @Test
    fun `a sentence that fits is not divided`() {
        assertEquals(listOf(SpeechWindow(0, 143, 0, 143)), speechWindows(FloatArray(143) { 1f }, 143))
        assertEquals(listOf(SpeechWindow(0, 5, 0, 5)), speechWindows(FloatArray(5) { 1f }, 143))
    }

    @Test
    fun `windows cover a long sentence once and keep context around every cut`() {
        for (frames in listOf(144, 200, 286, 411, 1200)) {
            val windows = speechWindows(FloatArray(frames) { ((it * 37) % 101).toFloat() }, 143)
            assertEquals(0, windows.first().from)
            assertEquals(frames, windows.last().to)
            windows.zip(windows.drop(1)).forEach { (earlier, later) ->
                assertEquals(earlier.to, later.from)
                assertTrue(later.from - later.start >= 10)
                assertTrue(earlier.start + earlier.frames - earlier.to >= 10)
            }
            assertTrue(windows.all { it.start >= 0 && it.frames <= 143 && it.from < it.to && it.start + it.frames <= frames })
        }
    }

    @Test
    fun `a sentence is joined where it is quietest`() {
        val energy = FloatArray(200) { if (it in 109..111) 0f else 5f }

        assertEquals(110, speechWindows(energy, 143).first().to)
    }

    @Test
    fun `joined windows give back the whole sentence`() {
        val sentence = FloatArray(411 * frameSize) { sin(it * 2 * PI / 97).toFloat() / 2 }
        val windows = speechWindows(FloatArray(411) { ((it * 37) % 101).toFloat() }, 143)

        val joined = joinWindows(windows, frameSize) { it.cutFrom(sentence) }

        assertArrayEquals(sentence, joined, 1e-3f)
    }

    @Test
    fun `a louder window is brought to the level of the previous one`() {
        val sentence = FloatArray(250 * frameSize) { sin(it * 2 * PI / 97).toFloat() / 2 }
        val windows = speechWindows(FloatArray(250) { 1f }, 143)

        val joined = joinWindows(windows, frameSize) { window ->
            val gain = if (window.start == 0) 1f else 1.4f
            window.cutFrom(sentence).also { audio -> audio.indices.forEach { audio[it] *= gain } }
        }

        assertArrayEquals(sentence, joined, 2e-3f)
    }

    private fun SpeechWindow.cutFrom(sentence: FloatArray) =
        sentence.copyOfRange(start * frameSize, (start + frames) * frameSize)
}
