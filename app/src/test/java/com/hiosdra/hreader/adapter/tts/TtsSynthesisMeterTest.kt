package com.hiosdra.hreader.adapter.tts

import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend.CPU
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend.NPU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit

class TtsSynthesisMeterTest {
    private val meter = TtsSynthesisMeter()

    @Test
    fun `word count ignores punctuation and symbols but includes numbers and non-Latin letters`() {
        assertEquals(5, speechWordCount("  Łódź,\nzażółć  gęślą — jaźń! 2026… 🔊 ", "pl"))
        assertEquals(3, speechWordCount("أهلاً وسهلاً بكم", "ar"))
        assertEquals(0, speechWordCount("... — ! 🔊", "en"))
    }

    @Test
    fun `rate weights each segment by its generation time`() {
        val first = meter.record(CPU, "One", "en", TimeUnit.MILLISECONDS.toNanos(100))
        assertEquals(600, first.wordsPerMinute)
        val next = meter.record(CPU, "Two three four", "en", TimeUnit.MILLISECONDS.toNanos(900))
        assertEquals(240, next.wordsPerMinute)
    }

    @Test
    fun `only the last five generated segments contribute`() {
        meter.record(CPU, "Old slow sentence", "en", TimeUnit.SECONDS.toNanos(10))
        repeat(4) { meter.record(CPU, "Short", "en", TimeUnit.MILLISECONDS.toNanos(100)) }
        val latest = meter.record(CPU, "A phrase", "en", TimeUnit.MILLISECONDS.toNanos(100))
        assertEquals(720, latest.wordsPerMinute)
    }

    @Test
    fun `moving onto the NPU or falling back to CPU starts a fresh measurement`() {
        meter.record(CPU, "One", "en", TimeUnit.SECONDS.toNanos(1))
        val fast = meter.record(NPU, "One two", "en", TimeUnit.MILLISECONDS.toNanos(50))
        assertEquals(NPU, fast.backend)
        assertEquals(2400, fast.wordsPerMinute)
        val fallback = meter.record(CPU, "Three", "en", TimeUnit.MILLISECONDS.toNanos(500))
        assertEquals(CPU, fallback.backend)
        assertEquals(120, fallback.wordsPerMinute)
    }

    @Test
    fun `invalid intervals and punctuation cannot fabricate a rate`() {
        assertNull(meter.record(CPU, "One", "en", 0).wordsPerMinute)
        assertNull(meter.record(CPU, "...", "en", 100).wordsPerMinute)
        assertEquals(90, meter.record(CPU, "One two three", "en", TimeUnit.SECONDS.toNanos(2)).wordsPerMinute)
        assertEquals(90, meter.record(CPU, "…", "en", TimeUnit.SECONDS.toNanos(1)).wordsPerMinute)
        assertNull(meter.record(NPU, "Next", "en", 0).wordsPerMinute)
    }
}
