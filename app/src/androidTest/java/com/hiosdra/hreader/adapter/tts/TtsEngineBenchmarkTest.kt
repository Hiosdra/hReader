package com.hiosdra.hreader.adapter.tts

import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import com.k2fsa.sherpa.onnx.GeneratedAudio
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.system.measureNanoTime
import kotlin.time.measureTimedValue

@RunWith(AndroidJUnit4::class)
class TtsEngineBenchmarkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()
    private val context = instrumentation.targetContext
    private val power = checkNotNull(context.getSystemService(PowerManager::class.java))
    private val defaults = TtsAdvancedSettings()

    @Test
    fun benchmarkInstalledModel() {
        assumeTrue(context.packageName == "com.hiosdra.hreader.ttsbenchmark")
        assumeTrue("arm64-v8a" in Build.SUPPORTED_64_BIT_ABIS)
        val model = TtsModel.valueOf(checkNotNull(arguments.getString("model")) {
            "Run tools/benchmark_tts.sh to provision models and select the benchmark case."
        })
        val settings = settingsFor(model)
        val manager = TtsModelManager(context, OkHttpClient())
        val artifact = checkNotNull(TtsModelPackageCatalog.packageFor(model))
        val directory = manager.directory(model)
        check(artifact.isComplete(directory)) { "Missing $model in ${context.packageName}" }
        val language = primaryLanguage(model)
        val engine = SherpaTtsEngine(manager)
        try {
            if (arguments.getString("sample") == "true") {
                saveSample(engine, model, language, settings)
                return
            }
            val trial = arguments.getString("trial")?.toInt() ?: 1
            val segments = segments(model, language)
            val words = segments.sumOf { countWords(it.text) }
            check(words > 0)
            report("trial=$trial device=${Build.MODEL} hardware=${Build.HARDWARE} sdk=${Build.VERSION.SDK_INT}")
            report("model=$model lang=$language segments=${segments.size} words=$words")
            measureSynthesis(engine, model, language, segments, words, settings)
            measureLoading(model, manager, artifact, directory)
        } finally {
            engine.release()
        }
    }

    private fun settingsFor(model: TtsModel): TtsAdvancedSettings {
        val threads = arguments.getString("threads")?.toInt() ?: defaults.numThreads
        val steps = arguments.getString("steps")?.toInt()
        require(threads in 1..8)
        require(steps == null || (model == TtsModel.SUPERTONIC && steps in 1..12))
        return defaults.copy(numThreads = threads, supertonicSteps = steps ?: defaults.supertonicSteps)
    }

    private fun saveSample(
        engine: SherpaTtsEngine,
        model: TtsModel,
        language: String,
        settings: TtsAdvancedSettings
    ) {
        val text = sampleArticle(language).lineSequence().first()
        val audio = engine.generate(model, text, 1f, language, settings)
        val file = File(context.cacheDir, "tts-sample.wav")
        check(GeneratedAudio(audio.samples, audio.sampleRate).save(file.absolutePath))
    }

    private fun measureSynthesis(
        engine: SherpaTtsEngine,
        model: TtsModel,
        language: String,
        segments: List<TtsSpeechSegment>,
        wordCount: Int,
        settings: TtsAdvancedSettings
    ) {
        engine.release()
        val thermal = power.currentThermalStatus
        val loadMs = measureMs { engine.prepare(model, settings) }
        var firstMs = 0.0
        var audioSeconds = 0.0
        val synthMs = measureMs {
            segments.forEachIndexed { index, segment ->
                val (audio, elapsed) = measureTimedValue {
                    engine.generate(model, segment.text, 1f, language, settings)
                }
                check(audio.sampleRate > 0 && audio.samples.isNotEmpty()) { "No audio from $model" }
                if (index == 0) firstMs = elapsed.inWholeNanoseconds / 1e6
                audioSeconds += audio.samples.size.toDouble() / audio.sampleRate
            }
        }
        val warmMs = measureMs { engine.prepare(model, settings) }
        engine.release()
        val steps = if (model == TtsModel.SUPERTONIC) settings.supertonicSteps else 0
        report(
            "model=$model threads=${settings.numThreads} steps=$steps thermal=$thermal " +
                "loadMs=%.3f warmMs=%.3f firstMs=%.3f readyMs=%.3f synthMs=%.3f audioS=%.3f rtf=%.5f wpm=%.1f"
                    .format(
                        Locale.US, loadMs, warmMs, firstMs, loadMs + firstMs, synthMs, audioSeconds,
                        synthMs / (1000 * audioSeconds), 60000 * wordCount / synthMs
                    )
        )
    }

    private fun measureLoading(
        model: TtsModel,
        manager: TtsModelManager,
        artifact: TtsModelPackage,
        directory: File
    ) {
        val integrityMs = measureMs { check(manager.hasValidIntegrity(model)) }
        val hashedBytes = (artifact.files + artifact.supplementalFiles).sumOf(RemoteFile::size)
        val marker = File(directory, ".hreader-integrity-v1")
        val metadataMs = measureMs {
            check(artifact.isComplete(directory))
            if (marker.isFile) check(marker.readText().isNotEmpty())
        }
        val config = OfflineTtsConfig(model = adapterFor(model).modelConfig(directory, artifact, defaults))
        val (tts, elapsed) = measureTimedValue { OfflineTts(null, config) }
        tts.release()
        report(
            "model=$model hashedBytes=$hashedBytes marker=${marker.isFile} " +
                "integrityMs=%.3f metadataMs=%.3f nativeMs=%.3f"
                    .format(Locale.US, integrityMs, metadataMs, elapsed.inWholeNanoseconds / 1e6)
        )
    }

    private fun report(line: String) {
        Log.i("TtsBenchmark", line)
        instrumentation.sendStatus(2, Bundle().apply { putString("tts_benchmark", line) })
    }

    private fun adapterFor(model: TtsModel): SherpaTtsModelAdapter = when (model) {
        TtsModel.SUPERTONIC -> SupertonicTtsModelAdapter
        TtsModel.KOKORO -> KokoroTtsModelAdapter
        TtsModel.COQUI_PL_MAI_FEMALE -> VitsTtsModelAdapter
        TtsModel.ANDROID -> error("Android TTS is not a Sherpa model")
    }

    private fun primaryLanguage(model: TtsModel): String = when (model) {
        TtsModel.SUPERTONIC -> "pl"
        TtsModel.KOKORO -> "en"
        TtsModel.COQUI_PL_MAI_FEMALE -> "pl"
        TtsModel.ANDROID -> "en"
    }

    private inline fun measureMs(block: () -> Unit): Double = measureNanoTime(block) / 1e6

    internal companion object {
        fun segments(model: TtsModel, language: String): List<TtsSpeechSegment> {
            val chunks = TtsTextProcessor.chunks(sampleArticle(language), addTerminalPunctuation = false).map {
                TtsChunk(text = it, boundaryBefore = TtsChunkBoundary.PARAGRAPH, language = language)
            }
            return TtsSpeechSegmenter.segments(TtsTextProcessor.forModel(model, chunks, language), 0).toList()
        }

        fun sampleArticle(language: String): String = if (language == "pl") {
            """
            Nowoczesne procesory mobilne łączą wysokowydajne rdzenie obliczeniowe ze wyspecjalizowanymi akceleratorami sieci neuronowych.
            Dzięki temu synteza mowy na urządzeniu może działać bez dostępu do sieci, zachowując prywatność użytkownika oraz niskie opóźnienia.
            Kluczowym wyzwaniem pozostaje jednak czas pierwszego uruchomienia modelu oraz przepustowość przetwarzania długich artykułów prasowych.
            W praktyce nawet niewielkie różnice w sposobie ładowania wag z pamięci masowej, liczbie użytych wątków oraz formacie kwantyzacji potrafią zmienić odczuwalną szybkość działania o rząd wielkości.
            """.trimIndent()
        } else {
            """
            Modern mobile processors combine high performance CPU cores with dedicated neural network accelerators.
            This allows on-device speech synthesis to run completely offline while preserving user privacy and low latency.
            The main engineering challenge remains cold model startup time and sustained throughput across long form articles.
            In practice, differences in weight loading, memory mapping, thread scheduling, and quantization format can shift perceived responsiveness by an order of magnitude.
            """.trimIndent()
        }

        fun countWords(text: String): Int =
            text.trim().split(Regex("\\s+")).count(String::isNotEmpty)
    }
}
