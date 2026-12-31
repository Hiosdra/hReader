package com.hiosdra.hreader.adapter.tts.npu

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import com.hiosdra.hreader.adapter.tts.SherpaTtsEngine
import com.hiosdra.hreader.adapter.tts.TtsModelManager
import com.hiosdra.hreader.adapter.tts.speechWordCount
import com.hiosdra.hreader.core.application.port.out.TtsBackendBenchmarker
import com.hiosdra.hreader.core.application.port.out.TtsBackendMeasurement
import com.hiosdra.hreader.core.application.port.out.TtsBenchmarkOutcome
import com.hiosdra.hreader.core.application.port.out.TtsPreferences
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import com.hiosdra.hreader.core.application.port.out.effectiveWordsPerMinute
import com.hiosdra.hreader.core.application.port.out.selectBestTtsBackend
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

internal class TtsBackendBenchmarkRunner(
    private val context: Context,
    private val modelManager: TtsModelManager,
    private val preferences: TtsPreferences
) : TtsBackendBenchmarker {
    override suspend fun benchmark(
        model: TtsModel,
        onProgress: (TtsSynthesisBackend) -> Unit
    ): TtsBenchmarkOutcome = withContext(Dispatchers.Default) {
        val settings = preferences.getTtsAdvancedSettings()
        val language = sampleLanguage(model)
        val warmup = warmupPhrase(language)
        val sample = samplePhrase(language)
        val words = speechWordCount(sample, language).coerceAtLeast(1)
        val measurements = mutableListOf<TtsBackendMeasurement>()

        onProgress(TtsSynthesisBackend.CPU)
        measureCpu(model, settings, language, warmup, sample, words)?.let(measurements::add)

        val power = context.getSystemService(PowerManager::class.java)
        if (power != null && GpuDevice.isCandidate(power)) {
            onProgress(TtsSynthesisBackend.GPU)
            measureAccelerated(
                model, settings, language, warmup, sample, words,
                TtsSynthesisBackend.GPU, INpuSpeech.BACKEND_GPU
            )?.let(measurements::add)
        }
        if (power != null && Snapdragon.isCandidate(power)) {
            onProgress(TtsSynthesisBackend.NPU)
            measureAccelerated(
                model, settings, language, warmup, sample, words,
                TtsSynthesisBackend.NPU, INpuSpeech.BACKEND_NPU
            )?.let(measurements::add)
        }

        val recommended = selectBestTtsBackend(measurements)
        preferences.setTtsBackendPreference(recommended)
        TtsBenchmarkOutcome(
            model = model,
            recommended = recommended,
            measurements = measurements
        )
    }

    private fun measureCpu(
        model: TtsModel,
        settings: TtsAdvancedSettings,
        language: String,
        warmup: String,
        sample: String,
        words: Int
    ): TtsBackendMeasurement? {
        val engine = SherpaTtsEngine(modelManager)
        return try {
            val start = SystemClock.elapsedRealtime()
            engine.prepare(model, settings)
            val warm = engine.generate(model, warmup, 1f, language, settings)
            if (warm.samples.isEmpty()) return null
            val startupMs = SystemClock.elapsedRealtime() - start
            val genStart = SystemClock.elapsedRealtime()
            val audio = engine.generate(model, sample, 1f, language, settings)
            val genMs = (SystemClock.elapsedRealtime() - genStart).coerceAtLeast(1L)
            if (audio.samples.isEmpty()) return null
            val wpm = (words * 60_000.0 / genMs).roundToInt().coerceAtLeast(1)
            TtsBackendMeasurement(
                backend = TtsSynthesisBackend.CPU,
                startupMs = startupMs,
                wordsPerMinute = wpm,
                effectiveWordsPerMinute = effectiveWordsPerMinute(startupMs, wpm)
            )
        } catch (_: Exception) {
            null
        } finally {
            engine.release()
        }
    }

    private suspend fun measureAccelerated(
        model: TtsModel,
        settings: TtsAdvancedSettings,
        language: String,
        warmup: String,
        sample: String,
        words: Int,
        expected: TtsSynthesisBackend,
        backendCode: Int
    ): TtsBackendMeasurement? {
        if (!hasPreparedVoice(context, model, backendCode)) {
            val prewarmed = NpuConnection(context, model, settings.numThreads, backend = backendCode).use { connection ->
                connection.bind() && withTimeoutOrNull(180_000L) { connection.awaitReady() } == true
            }
            if (!prewarmed) return null
        }
        return NpuConnection(context, model, settings.numThreads, backend = backendCode).use { connection ->
            val start = SystemClock.elapsedRealtime()
            if (!connection.bind()) return null
            val ready = withTimeoutOrNull(15_000L) { connection.awaitReady() } == true
            if (!ready) return null
            val warm = connection.generate(warmup, language, 1f, settings) ?: return null
            if (warm.backend != expected || warm.samples.isEmpty()) return null
            val startupMs = SystemClock.elapsedRealtime() - start
            val genStart = SystemClock.elapsedRealtime()
            val audio = connection.generate(sample, language, 1f, settings) ?: return null
            val genMs = (SystemClock.elapsedRealtime() - genStart).coerceAtLeast(1L)
            if (audio.backend != expected || audio.samples.isEmpty()) return null
            val wpm = (words * 60_000.0 / genMs).roundToInt().coerceAtLeast(1)
            TtsBackendMeasurement(
                backend = expected,
                startupMs = startupMs,
                wordsPerMinute = wpm,
                effectiveWordsPerMinute = effectiveWordsPerMinute(startupMs, wpm)
            )
        }
    }

    private fun sampleLanguage(model: TtsModel): String =
        if (model == TtsModel.KOKORO) "en" else "pl"

    private fun warmupPhrase(language: String): String =
        if (language == "en") "Hello." else "Witaj."

    private fun samplePhrase(language: String): String =
        if (language == "en") {
            "The morning train arrived at the station on time. We continued our journey through the mountains."
        } else {
            "Poranny pociąg przyjechał na stację punktualnie. Ruszyliśmy w dalszą drogę przez góry."
        }
}
