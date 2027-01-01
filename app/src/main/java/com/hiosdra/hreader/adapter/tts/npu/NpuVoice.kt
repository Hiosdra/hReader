package com.hiosdra.hreader.adapter.tts.npu

import com.hiosdra.hreader.adapter.tts.TtsTextProcessor
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

internal fun interface NpuVoice {
    fun generate(text: String, language: String, speed: Float, settings: TtsAdvancedSettings): FloatArray?
}

internal val TtsModel.sampleRate: Int
    get() = when (this) {
        TtsModel.SUPERTONIC -> 44100
        TtsModel.COQUI_PL_MAI_FEMALE -> 22050
        TtsModel.KOKORO -> 24000
        else -> error("Unsupported model")
    }

internal fun File.readStyle(offset: Int, count: Int): FloatArray {
    val bytes = ByteArray(count * Float.SIZE_BYTES)
    RandomAccessFile(this, "r").use {
        it.seek(offset.toLong())
        it.readFully(bytes)
    }
    return FloatArray(count).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
}

internal fun synthesizeParts(
    text: String,
    limit: Int,
    synthesize: (String) -> FloatArray?
): FloatArray? {
    val pending = ArrayDeque<String>()
    pending.add(text.trim())
    val audio = mutableListOf<FloatArray>()
    while (pending.isNotEmpty()) {
        val piece = pending.removeFirst()
        if (piece.isBlank()) return null
        val samples = if (piece.length <= limit) synthesize(piece) else null
        if (samples != null) {
            if (samples.isEmpty()) return null
            audio.add(samples)
            continue
        }
        val (first, second) = divide(piece) ?: return null
        pending.addFirst(second)
        pending.addFirst(first)
    }
    return audio.joinSamples()
}

private fun divide(text: String): Pair<String, String>? {
    val sentences = TtsTextProcessor.sentences(text)
    if (sentences.size > 1) {
        val lengths = sentences.runningFold(0) { length, sentence -> length + sentence.length }
        val count = (1 until sentences.size).minBy { abs(text.length / 2 - lengths[it]) }
        return sentences.take(count).joinToString(" ") to sentences.drop(count).joinToString(" ")
    }
    val middle = text.length / 2
    val words = (1 until text.length).filter { text[it - 1].isWhitespace() || Character.isIdeographic(text[it - 1].code) }
    val clauses = (1 until text.length).filter {
        abs(middle - it) <= text.length / 4 &&
            (text[it - 1] in "、，；：" || text[it - 1] in ",;:" && text[it].isWhitespace())
    }
    val split = clauses.ifEmpty { words }.minByOrNull { abs(middle - it) } ?: return null
    return text.substring(0, split).trim() to text.substring(split).trim()
}

internal fun List<LongArray>.synthesizeSentences(synthesize: (LongArray) -> FloatArray?): FloatArray? {
    return map { ids ->
        if (ids.isEmpty()) return null
        synthesize(ids) ?: return null
    }.joinSamples()
}

private fun List<FloatArray>.joinSamples(): FloatArray? {
    if (isEmpty() || any { it.isEmpty() }) return null
    if (size == 1) return first()
    val output = FloatArray(sumOf { it.size })
    var index = 0
    for (part in this) {
        part.copyInto(output, index)
        index += part.size
    }
    return output
}

internal fun FloatArray.scaleSilence(sampleRate: Int, scale: Float): FloatArray {
    if (scale == 1f) return this
    var read = 0
    var write = 0
    while (read < size) {
        val start = read
        while (read < size && abs(this[read]) <= 0.01f) read++
        val quiet = read - start
        if (quiet > 0) {
            val threshold = sampleRate / 5
            val isPause = quiet > threshold || quiet == threshold && read < size
            val length = if (isPause) (quiet * scale).toInt() else quiet
            if (write != start) copyInto(this, write, start, start + length)
            write += length
        }
        if (read < size) this[write++] = this[read++]
    }
    return if (write == size) this else copyOf(write)
}

internal fun FloatArray.resizeRows(rows: Int, width: Int, start: Int = 0): FloatArray {
    val stride = size / rows
    require(stride * rows == size && start in 0 until stride && width > 0)
    if (width == stride && start == 0) return this
    val length = minOf(stride - start, width)
    val result = FloatArray(rows * width)
    repeat(rows) { row ->
        val offset = row * stride + start
        copyInto(result, row * width, offset, offset + length)
    }
    return result
}

internal fun decodeWindows(
    features: FloatArray,
    frames: Int,
    decode: (FloatArray) -> FloatArray
): FloatArray {
    val window = 72
    val overlap = 11
    val scale = 256
    require(frames in 1..1024 && features.size == 192 * 1024)
    val output = FloatArray(frames * scale)
    var at = 0
    while (at < frames) {
        val offset = minOf(at - overlap, frames - window).coerceAtLeast(0)
        val end = if (offset + window >= frames) frames else offset + window - overlap
        val data = features.resizeRows(192, window, offset)
        if (frames < window) repeat(192) { data.fill(0f, it * window + frames, (it + 1) * window) }
        val audio = decode(data)
        require(audio.size == window * scale)
        audio.copyInto(output, at * scale, (at - offset) * scale, (end - offset) * scale)
        at = end
    }
    return output
}
