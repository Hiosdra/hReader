package com.hiosdra.hreader.adapter.tts.npu

import kotlin.math.PI
import kotlin.math.sin

internal data class SpeechWindow(val start: Int, val frames: Int, val from: Int, val to: Int)

internal class SpeechStatistics(val means: FloatArray, val variances: FloatArray) {
    companion object {
        fun combined(parts: List<Pair<SpeechWindow, SpeechStatistics>>): SpeechStatistics {
            val frames = parts.sumOf { (window, _) -> window.to - window.from }
            val means = FloatArray(parts.first().second.means.size)
            val squares = FloatArray(means.size)
            parts.forEach { (window, part) ->
                val share = (window.to - window.from).toFloat() / frames
                for (index in means.indices) {
                    means[index] += share * part.means[index]
                    squares[index] += share * (part.variances[index] + part.means[index] * part.means[index])
                }
            }
            val variances = FloatArray(means.size) { (squares[it] - means[it] * means[it]).coerceAtLeast(0f) }
            return SpeechStatistics(means, variances)
        }
    }
}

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
    windows.forEachIndexed { index, window ->
        val samples = decode(window)
        require(samples.size == window.frames * frameSize)
        val isLast = index == windows.lastIndex
        val cut = window.from * frameSize
        val first = if (index == 0) 0 else cut - fade
        val last = if (isLast) output.size else window.to * frameSize + fade
        for (position in first until last) {
            val rise = if (index == 0) 1f else fadeIn(position - first, 2 * fade)
            val fall = if (isLast) 0f else fadeIn(position - (last - 2 * fade), 2 * fade)
            output[position] += samples[position - window.start * frameSize] * rise * (1f - fall)
        }
    }
    return output
}

private fun fadeIn(position: Int, length: Int): Float {
    val progress = sin(position.coerceIn(0, length) * PI / 2 / length)
    return (progress * progress).toFloat()
}

private const val CONTEXT = 10
private const val SEARCH = 36
private const val FADE_PERCENT = 80
