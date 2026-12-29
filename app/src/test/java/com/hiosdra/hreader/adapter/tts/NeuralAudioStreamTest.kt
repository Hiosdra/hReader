package com.hiosdra.hreader.adapter.tts

import android.media.AudioTrack
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class NeuralAudioStreamTest {
    @Test
    fun `a prefetched segment changes the indicator only when playback reaches its first frame`() = runBlocking {
        var played = 0
        val track = mockk<AudioTrack> {
            every { playbackHeadPosition } answers { played }
            every { write(any<FloatArray>(), any(), any(), AudioTrack.WRITE_BLOCKING) } answers { arg<Int>(2) }
        }
        val stream = NeuralAudioStream(track, 1000) {}
        val started = mutableListOf<TtsSynthesisBackend>()
        val first = TtsAudio(FloatArray(10), 1000).withTrailingSilence(5)
        val second = TtsAudio(FloatArray(10), 1000, TtsSynthesisBackend.NPU).withTrailingSilence(5)
        stream.markSegmentStart { started += first.backend }
        stream.write(first.samples)
        stream.markSegmentStart { started += second.backend }
        stream.write(second.samples)
        played = 14
        stream.write(floatArrayOf())
        assertEquals(listOf(TtsSynthesisBackend.CPU), started)
        played = 15
        stream.write(floatArrayOf())
        stream.write(floatArrayOf())
        assertEquals(listOf(TtsSynthesisBackend.CPU, TtsSynthesisBackend.NPU), started)
    }
}
