package com.hiosdra.hreader.adapter.tts.npu

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NpuVoiceTest {
    @Test
    fun `a different interval is selected for each feature channel`() {
        val data = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f)
        assertArrayEquals(floatArrayOf(2f, 3f, 5f, 6f), data.resizeRows(2, 2, 1), 0f)
        assertArrayEquals(floatArrayOf(1f, 2f, 3f, 0f, 4f, 5f, 6f, 0f), data.resizeRows(2, 4), 0f)
    }

    @Test
    fun `overlapping decoder windows preserve every sample exactly once`() {
        for (frames in listOf(1, 21, 71, 72, 73, 99, 122, 123, 146, 321, 1024)) {
            val values = FloatArray(192 * 1024) { (it % 1024 + 1).toFloat() }
            val decoded = decodeWindows(values, frames) { block ->
                assertEquals(192 * 72, block.size)
                if (frames < 72) {
                    assertEquals(0f, block[frames], 0f)
                    assertEquals(0f, block.last(), 0f)
                }
                FloatArray(72 * 256) { (block[it / 256] - 1f) * 256f + it % 256 }
            }
            assertArrayEquals(FloatArray(frames * 256) { it.toFloat() }, decoded, 0f)
        }
    }

    @Test
    fun `a phrase with too many predicted frames is retried in order`() {
        val expected = listOf("one", "two", "three", "four")
        val audio = synthesizeParts(expected.joinToString(" "), 32) { part ->
            if (part.contains(' ')) null else floatArrayOf(expected.indexOf(part).toFloat())
        }
        assertArrayEquals(floatArrayOf(0f, 1f, 2f, 3f), checkNotNull(audio), 0f)
    }

    @Test
    fun `failed synthesis of an indivisible word defers the entire segment to CPU`() {
        assertNull(synthesizeParts("Good supercalifragilistic", 6) { floatArrayOf(1f) })
        assertNull(synthesizeParts("short", 30) { null })
        assertNull(synthesizeParts("  ", 19) { floatArrayOf(1f) })
    }

    @Test
    fun `the callback exposes the exact method Sherpa looks up through JNI`() {
        val collector = SherpaSentenceCollector()
        val invoke = collector.javaClass.getMethod("invoke", FloatArray::class.java)
        assertEquals(Int::class.javaObjectType, invoke.returnType)
        assertEquals(1, invoke.invoke(collector, floatArrayOf(3f, 4f, 3f)))
        assertArrayEquals(floatArrayOf(3f, 4f, 3f), collector.sentences.single(), 0f)
    }

    @Test
    fun `each sentence uses its own tokens and missing output discards the whole segment`() {
        val sentences = listOf(longArrayOf(3, 5, 3), longArrayOf(3, 9, 3))
        val output = sentences.synthesizeSentences { floatArrayOf(it[1].toFloat()) }
        assertArrayEquals(floatArrayOf(5f, 9f), checkNotNull(output), 0f)
        assertNull(sentences.synthesizeSentences { if (it[1] == 9L) null else floatArrayOf(5f) })
        assertNull(emptyList<LongArray>().synthesizeSentences { floatArrayOf(1f) })
    }

    @Test
    fun `a sentence break is preferred to a closer space between words`() {
        val parts = mutableListOf<String>()
        synthesizeParts("The train arrived on time. We continued.", 27) {
            parts += it
            floatArrayOf(1f)
        }
        assertEquals(listOf("The train arrived on time.", "We continued."), parts)
    }

    @Test
    fun `an uneven pair of sentences is divided between them`() {
        assertEquals(
            listOf("Yes.", "We continued our journey through the mountains."),
            partsOf("Yes. We continued our journey through the mountains.", 48)
        )
    }

    @Test
    fun `a long sentence is divided at a pause before a space between words`() {
        assertEquals(
            listOf("When the morning train arrived,", "we continued our journey on foot."),
            partsOf("When the morning train arrived, we continued our journey on foot.", 40)
        )
    }

    private fun partsOf(text: String, limit: Int) = buildList {
        synthesizeParts(text, limit) {
            add(it)
            floatArrayOf(1f)
        }
    }

    @Test
    fun `a phrase without spaces can split between Chinese characters`() {
        val audio = synthesizeParts("语音合成", 1) { floatArrayOf(it.single().code.toFloat()) }
        assertArrayEquals("语音合成".map { it.code.toFloat() }.toFloatArray(), checkNotNull(audio), 0f)
    }

    @Test
    fun `silence scale leaves short gaps and spoken samples alone`() {
        val audio = floatArrayOf(1f, 0f, 2f, 0f, 0f, 0f, 0f, -1f, -0.005f, 0f, 0f)
        assertArrayEquals(audio, audio.copyOf().scaleSilence(10, 1f), 0f)
        assertArrayEquals(floatArrayOf(1f, 0f, 2f, 0f, 0f, -1f, -0.005f), audio.copyOf().scaleSilence(10, 0.5f), 0f)
        assertArrayEquals(floatArrayOf(1f, 0f, 2f, -1f), audio.scaleSilence(10, 0f), 0f)
    }

    @Test
    fun `Supertonic normalizes diacritics before indexing and retains the language tag`() {
        assertEquals("<pl>Zaz\u0307o\u0301łc\u0301.</pl>", supertonicText("  Zażółć  ", "pl"))
        assertEquals("<en>Why - now?</en>", supertonicText("Why — now ? 😊", "en"))
        assertEquals("<de>so!</de>", supertonicText("so!", "de"))
    }
}
