package com.hiosdra.hreader.adapter.tts.npu

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

internal data class SpeechWindow(val start: Int, val frames: Int, val from: Int, val to: Int)

internal fun speechWindows(energy: FloatArray, width: Int): List<SpeechWindow> {
    require(energy.isNotEmpty() && width >= 2 * (CONTEXT + SEARCH))
    val windows = mutableListOf<SpeechWindow>()
    var start = 0
    var from = 0
    while (energy.size - start > width) {
        val latest = start + width - CONTEXT
        val cut = (latest - SEARCH until latest).minBy { energy[it - 1] + energy[it] + energy[it + 1] }
        windows += SpeechWindow(start, width, from, cut)
        from = cut
        start = cut - CONTEXT
    }
    start = minOf(start, energy.size - width).coerceAtLeast(0)
    return windows + SpeechWindow(start, energy.size - start, from, energy.size)
}

internal fun joinWindows(
    windows: List<SpeechWindow>,
    frameSize: Int,
    decode: (SpeechWindow) -> FloatArray
): FloatArray {
    val output = FloatArray(windows.last().to * frameSize)
    val fade = frameSize * FADE_PERCENT / 100
    var previous: Pair<SpeechWindow, FloatArray>? = null
    windows.forEachIndexed { index, window ->
        val samples = decode(window)
        require(samples.size == window.frames * frameSize)
        previous?.let { (earlier, audio) -> samples.matchLoudness(window, earlier, audio, frameSize) }
        val isLast = index == windows.lastIndex
        val cut = window.from * frameSize
        val first = if (index == 0) 0 else cut - fade
        val last = if (isLast) output.size else window.to * frameSize + fade
        for (position in first until last) {
            val rise = if (index == 0) 1f else fadeIn(position - first, 2 * fade)
            val fall = if (isLast) 0f else fadeIn(position - (last - 2 * fade), 2 * fade)
            output[position] += samples[position - window.start * frameSize] * rise * (1f - fall)
        }
        previous = window to samples
    }
    return output
}

private fun FloatArray.matchLoudness(window: SpeechWindow, earlier: SpeechWindow, audio: FloatArray, frameSize: Int) {
    val begin = window.start + UNSTEADY_EDGE
    val end = earlier.start + earlier.frames - UNSTEADY_EDGE
    val reference = audio.power((begin - earlier.start) * frameSize, (end - earlier.start) * frameSize)
    val own = power((begin - window.start) * frameSize, (end - window.start) * frameSize)
    val gain = sqrt((reference + SILENCE) / (own + SILENCE)).toFloat().coerceIn(0.5f, 1.5f)
    for (index in indices) this[index] *= gain
}

private fun FloatArray.power(from: Int, to: Int): Double {
    var sum = 0.0
    for (index in from until to) sum += this[index].toDouble() * this[index]
    return sum
}

private fun fadeIn(position: Int, length: Int): Float {
    val progress = sin(position.coerceIn(0, length) * PI / 2 / length)
    return (progress * progress).toFloat()
}

private const val CONTEXT = 10
private const val SEARCH = 36
private const val UNSTEADY_EDGE = 2
private const val FADE_PERCENT = 80
private const val SILENCE = 1e-4
