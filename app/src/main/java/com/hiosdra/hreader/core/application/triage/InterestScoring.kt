package com.hiosdra.hreader.core.application.triage

import com.hiosdra.hreader.core.application.story.cosineSimilarity

const val MIN_INTEREST_SIGNALS = 20
const val INTEREST_THRESHOLD = 0.62f
private const val NEAREST_SIGNALS = 3

fun interestScore(vector: FloatArray, signals: List<FloatArray>): Float {
    if (signals.isEmpty()) return 0f
    return signals.map { cosineSimilarity(vector, it) }
        .sortedDescending()
        .take(NEAREST_SIGNALS)
        .average()
        .toFloat()
}
