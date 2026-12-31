package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.tts.TtsBackendPreference
import com.hiosdra.hreader.core.application.tts.TtsModel
import kotlin.math.roundToInt

data class TtsBackendMeasurement(
    val backend: TtsSynthesisBackend,
    val startupMs: Long,
    val wordsPerMinute: Int,
    val effectiveWordsPerMinute: Int
)

data class TtsBenchmarkOutcome(
    val model: TtsModel,
    val recommended: TtsBackendPreference,
    val measurements: List<TtsBackendMeasurement>
)

interface TtsBackendBenchmarker {
    suspend fun benchmark(
        model: TtsModel,
        onProgress: (TtsSynthesisBackend) -> Unit = {}
    ): TtsBenchmarkOutcome
}

fun effectiveWordsPerMinute(
    startupMs: Long,
    wordsPerMinute: Int,
    referenceWords: Int = 300
): Int {
    if (wordsPerMinute <= 0) return 0
    val startupMinutes = startupMs.coerceAtLeast(0L) / 60_000.0
    val generationMinutes = referenceWords.toDouble() / wordsPerMinute
    val totalMinutes = startupMinutes + generationMinutes
    if (totalMinutes <= 0.0) return wordsPerMinute
    return (referenceWords / totalMinutes).roundToInt().coerceAtLeast(1)
}

fun selectBestTtsBackend(measurements: List<TtsBackendMeasurement>): TtsBackendPreference {
    val winner = measurements.maxWithOrNull(
        compareBy<TtsBackendMeasurement> { it.effectiveWordsPerMinute }
            .thenBy { it.wordsPerMinute }
            .thenByDescending { it.startupMs }
    ) ?: return TtsBackendPreference.CPU
    return when (winner.backend) {
        TtsSynthesisBackend.NPU -> TtsBackendPreference.NPU
        TtsSynthesisBackend.GPU -> TtsBackendPreference.GPU
        TtsSynthesisBackend.CPU -> TtsBackendPreference.CPU
    }
}
