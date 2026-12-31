package com.hiosdra.hreader.adapter.tts.npu

import com.hiosdra.hreader.core.application.port.out.TtsBackendMeasurement
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import com.hiosdra.hreader.core.application.port.out.effectiveWordsPerMinute
import com.hiosdra.hreader.core.application.port.out.selectBestTtsBackend
import com.hiosdra.hreader.core.application.tts.TtsBackendPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsBackendBenchmarkTest {
    @Test
    fun `effective speed accounts for both startup time and generation speed`() {
        val fastStart = effectiveWordsPerMinute(startupMs = 500, wordsPerMinute = 1000)
        val slowStart = effectiveWordsPerMinute(startupMs = 10_000, wordsPerMinute = 1000)
        assertTrue(fastStart > slowStart)
        assertEquals(0, effectiveWordsPerMinute(startupMs = 1000, wordsPerMinute = 0))
    }

    @Test
    fun `picks the backend with the highest effective throughput`() {
        val cpu = TtsBackendMeasurement(
            backend = TtsSynthesisBackend.CPU,
            startupMs = 1200,
            wordsPerMinute = 2500,
            effectiveWordsPerMinute = effectiveWordsPerMinute(1200, 2500)
        )
        val gpu = TtsBackendMeasurement(
            backend = TtsSynthesisBackend.GPU,
            startupMs = 2500,
            wordsPerMinute = 600,
            effectiveWordsPerMinute = effectiveWordsPerMinute(2500, 600)
        )
        val npu = TtsBackendMeasurement(
            backend = TtsSynthesisBackend.NPU,
            startupMs = 800,
            wordsPerMinute = 3200,
            effectiveWordsPerMinute = effectiveWordsPerMinute(800, 3200)
        )
        assertEquals(TtsBackendPreference.NPU, selectBestTtsBackend(listOf(cpu, gpu, npu)))
        assertEquals(TtsBackendPreference.CPU, selectBestTtsBackend(listOf(cpu, gpu)))
    }

    @Test
    fun `picks GPU when its generation speed outweighs startup latency`() {
        val cpu = TtsBackendMeasurement(
            backend = TtsSynthesisBackend.CPU,
            startupMs = 1500,
            wordsPerMinute = 350,
            effectiveWordsPerMinute = effectiveWordsPerMinute(1500, 350)
        )
        val gpu = TtsBackendMeasurement(
            backend = TtsSynthesisBackend.GPU,
            startupMs = 2500,
            wordsPerMinute = 520,
            effectiveWordsPerMinute = effectiveWordsPerMinute(2500, 520)
        )
        assertEquals(TtsBackendPreference.GPU, selectBestTtsBackend(listOf(cpu, gpu)))
    }

    @Test
    fun `falls back to CPU when no measurement succeeded`() {
        assertEquals(TtsBackendPreference.CPU, selectBestTtsBackend(emptyList()))
    }
}
