package com.hiosdra.hreader.adapter.tts.npu

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NpuCacheTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `a different model or software build cannot reuse the compiled voice`() {
        val cache = folder.newFolder()
        cache.resolve("encoder.ctx.onnx").writeText("graph")
        cache.resolve("encoder.ctx_qnn.bin").writeText("weights")
        assertFalse(cache.matchesVoice("v1"))
        cache.markVoiceReady("v1")
        assertTrue(cache.matchesVoice("v1"))
        assertFalse(cache.matchesVoice("v2"))
        cache.resolve("encoder.ctx_qnn.bin").delete()
        assertFalse(cache.matchesVoice("v1"))
    }

    @Test
    fun `a truncated stage or interrupted write cannot appear ready`() {
        val cache = folder.newFolder()
        val graph = cache.resolve("text.onnx")
        graph.writeText("complete graph")
        cache.markVoiceReady("model")
        assertTrue(cache.matchesVoice("model"))
        graph.writeText("partial")
        assertFalse(cache.matchesVoice("model"))
        cache.markVoiceReady("new model")
        assertTrue(cache.matchesVoice("new model"))
        cache.resolve("ready").renameTo(cache.resolve("ready.tmp"))
        assertFalse(cache.matchesVoice("new model"))
    }
}
