package com.hiosdra.hreader.core.application.triage

import com.hiosdra.hreader.core.application.story.cosineSimilarity

const val MIN_INTEREST_SIGNALS = 20
const val INTEREST_FLOOR = 0.5f
private const val NEAREST_SIGNALS = 3
private const val CALIBRATION_SAMPLE = 200
private const val CALIBRATION_QUANTILE = 0.25

fun interestScore(vector: FloatArray, signals: List<FloatArray>): Float {
    if (signals.isEmpty()) return 0f
    return signals.map { cosineSimilarity(vector, it) }
        .sortedDescending()
        .take(NEAREST_SIGNALS)
        .average()
        .toFloat()
}

fun calibratedInterestThreshold(signals: List<FloatArray>): Float {
    if (signals.size <= NEAREST_SIGNALS) return 1f
    val step = maxOf(1, signals.size / CALIBRATION_SAMPLE)
    val selfScores = signals.indices.step(step).map { index ->
        interestScore(signals[index], signals.filterIndexed { other, _ -> other != index })
    }.sorted()
    val quantile = selfScores[(selfScores.size * CALIBRATION_QUANTILE).toInt().coerceAtMost(selfScores.lastIndex)]
    return maxOf(INTEREST_FLOOR, quantile)
}
