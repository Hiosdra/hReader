package com.hiosdra.hreader.adapter.tts

import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hiosdra.hreader.adapter.tts.npu.AcceleratedTtsEngine
import com.hiosdra.hreader.adapter.tts.npu.INpuSpeech
import com.hiosdra.hreader.adapter.tts.npu.NpuConnection
import com.hiosdra.hreader.adapter.tts.npu.QnnSessions
import com.hiosdra.hreader.adapter.tts.npu.SherpaTokenizer
import com.hiosdra.hreader.adapter.tts.npu.TtsBackendBenchmarkRunner
import com.hiosdra.hreader.adapter.tts.npu.gpuCache
import com.hiosdra.hreader.adapter.tts.npu.hasCompiledVoice
import com.hiosdra.hreader.adapter.tts.npu.hasGpuVoice
import com.hiosdra.hreader.adapter.tts.npu.npuCache
import com.hiosdra.hreader.adapter.tts.npu.sampleRate
import com.hiosdra.hreader.core.application.port.out.TtsPreferences
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsBackendPreference
import com.hiosdra.hreader.core.application.tts.TtsModel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class NpuTtsEngineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val arguments = InstrumentationRegistry.getArguments()
    private val settings = TtsAdvancedSettings()
    private lateinit var model: TtsModel
    private val text: String
        get() = if (model == TtsModel.KOKORO) {
            "The morning train arrived at the station on time. We continued our journey through the mountains."
        } else {
            "Poranny pociąg przyjechał na stację punktualnie. Ruszyliśmy w dalszą drogę przez góry."
        }
    private val language: String get() = if (model == TtsModel.KOKORO) "en" else "pl"

    @Before
    fun isolatedPackageOnly() {
        assumeTrue(context.packageName == "com.hiosdra.hreader.ttsbenchmark")
        assumeTrue(arguments.containsKey("model"))
        model = TtsModel.valueOf(checkNotNull(arguments.getString("model")))
        check(NpuConnection.supported(context, model))
        check(manager().hasValidIntegrity(model))
    }

    @Test
    fun prepareAndSynthesize() {
        val start = SystemClock.elapsedRealtime()
        QnnSessions(context, model, settings.numThreads).use { sessions ->
            val voice = sessions.open()
            val ready = SystemClock.elapsedRealtime()
            val cache = npuCache(context, model)
            val stages = cache.listFiles().orEmpty().count { it.name.endsWith(".ctx.onnx") }
            val expected = when (model) {
                TtsModel.SUPERTONIC -> 8
                TtsModel.KOKORO -> 1
                else -> 2
            }
            assertEquals(expected, stages)
            status("openMs=${ready - start} stages=$stages bytes=${cache.walk().filter { it.isFile }.sumOf { it.length() }}")
            val samples = checkNotNull(voice.generate(text, language, 1f, settings))
            validate(samples, "direct", SystemClock.elapsedRealtime() - ready)
            val other = settings.copy(supertonicSpeaker = 8, supertonicSteps = 4, kokoroSpeaker = 7)
            val phrase = if (model == TtsModel.KOKORO) "Today is a sunny day." else "Dzisiaj jest słoneczny dzień."
            val before = SystemClock.elapsedRealtime()
            validate(checkNotNull(voice.generate(phrase, language, 1.15f, other)), "alternate", SystemClock.elapsedRealtime() - before)
            if (model == TtsModel.KOKORO) {
                val started = SystemClock.elapsedRealtime()
                val chinese = voice.generate("今天天气很好。", "zh", 1f, settings.copy(kokoroSpeaker = 46))
                validate(checkNotNull(chinese), "chinese", SystemClock.elapsedRealtime() - started)
            }
        }
    }

    @Test
    fun compareDurationWithSherpa() {
        assumeTrue(model == TtsModel.COQUI_PL_MAI_FEMALE || model == TtsModel.KOKORO)
        val options = settings.copy(
            silenceScale = 1f,
            vitsNoiseScale = 0f,
            vitsDurationNoiseScale = 0f,
            kokoroSpeaker = 46
        )
        val chinese = model == TtsModel.KOKORO
        val phrase = if (chinese) "今天天气很好。" else text
        val lang = if (chinese) "zh" else language
        val original = SherpaTtsEngine(manager())
        val start = SystemClock.elapsedRealtime()
        val reference = try {
            original.generate(model, phrase, 1f, lang, options).samples
        } finally {
            original.release()
        }
        val ready = SystemClock.elapsedRealtime()
        val generated = QnnSessions(context, model, options.numThreads).use { sessions ->
            val voice = sessions.open()
            if (model == TtsModel.COQUI_PL_MAI_FEMALE) {
                SherpaTokenizer(sessions).use { tokenizer ->
                    val sentences = tokenizer.sentences(text)
                    assertEquals(2, sentences.size)
                    assertTrue(sentences.all { it.first() == 3L && it.last() == 3L })
                    assertEquals(text.length * 2 + 2, sentences.sumOf { it.size })
                }
            }
            checkNotNull(voice.generate(phrase, lang, 1f, options))
        }
        val end = SystemClock.elapsedRealtime()
        val label = if (chinese) "chinese" else "sentences"
        validate(reference, label + "Cpu", ready - start)
        validate(generated, label + "Npu", end - ready)
        val tolerance = if (chinese) model.sampleRate / 20 else reference.size / 10
        assertTrue(abs(reference.size - generated.size) <= tolerance)
    }

    @Test
    fun recoversFromMissingContext() {
        val cache = npuCache(context, model)
        check(cache.resolve("ready").isFile)
        val damaged = cache.resolve(when (model) {
            TtsModel.SUPERTONIC -> "duration96.ctx.onnx"
            TtsModel.COQUI_PL_MAI_FEMALE -> "flow.ctx.onnx"
            TtsModel.KOKORO -> "generator.ctx.onnx"
            else -> error("Not a neural model")
        })
        check(damaged.delete())
        assertTrue(!hasCompiledVoice(context, model))
        runBlocking { NpuConnection.afterDownload(context, model) }
        assertTrue(damaged.isFile && hasCompiledVoice(context, model))
        cachedPlaybackUsesTheService()
    }

    @Test
    fun coldPlaybackTransitionsToNpu() {
        val cache = npuCache(context, model)
        check(!cache.exists() || cache.deleteRecursively())
        val original = SherpaTtsEngine(manager())
        var fallbackCalls = 0
        val cpu = object : NeuralTtsEngine by original {
            override fun generate(
                model: TtsModel,
                text: String,
                speed: Float,
                language: String,
                settings: TtsAdvancedSettings
            ): TtsAudio {
                fallbackCalls++
                return original.generate(model, text, speed, language, settings)
            }
        }
        val engine = AcceleratedTtsEngine(context, cpu)
        try {
            val start = SystemClock.elapsedRealtime()
            engine.prepare(model, settings)
            val word = if (model == TtsModel.KOKORO) "Hello." else "Witaj."
            val first = engine.generate(model, word, 1f, language, settings)
            validate(first.samples, "cold", SystemClock.elapsedRealtime() - start)
            assertEquals(TtsSynthesisBackend.CPU, first.backend)
            assertEquals(1, fallbackCalls)
            runBlocking { withTimeout(300_000L) { first.npuPreparation?.await() } }
            assertTrue("Missing cached voice", cache.resolve("ready").isFile)
            val warmed = SystemClock.elapsedRealtime()
            val second = engine.generate(model, text, 1f, language, settings)
            validate(second.samples, "transition", SystemClock.elapsedRealtime() - warmed)
            assertEquals(TtsSynthesisBackend.NPU, second.backend)
            assertNull(second.npuPreparation)
            assertEquals(1, fallbackCalls)
        } finally {
            engine.release()
        }
    }

    @Test
    fun cachedPlaybackUsesTheService() {
        check(npuCache(context, model).resolve("ready").isFile)
        val cpu = object : NeuralTtsEngine {
            override val supportedModels = setOf(model)
            override fun prepare(model: TtsModel, settings: TtsAdvancedSettings) = error("Unexpected CPU preparation")
            override fun generate(
                model: TtsModel,
                text: String,
                speed: Float,
                language: String,
                settings: TtsAdvancedSettings
            ): TtsAudio = error("Unexpected CPU fallback")
            override fun release() = Unit
        }
        runPlayback(AcceleratedTtsEngine(context, cpu), TtsSynthesisBackend.NPU)
    }

    @Test
    fun prepareAndSynthesizeGpu() {
        val start = SystemClock.elapsedRealtime()
        QnnSessions(context, model, settings.numThreads, TtsSynthesisBackend.GPU).use { sessions ->
            val voice = sessions.open()
            val ready = SystemClock.elapsedRealtime()
            val cache = gpuCache(context, model)
            status("gpuOpenMs=${ready - start} bytes=${cache.walk().filter { it.isFile }.sumOf { it.length() }}")
            val samples = checkNotNull(voice.generate(text, language, 1f, settings))
            validate(samples, "gpuDirect", SystemClock.elapsedRealtime() - ready)
            val other = settings.copy(supertonicSpeaker = 8, supertonicSteps = 4, kokoroSpeaker = 7)
            val phrase = if (model == TtsModel.KOKORO) "Today is a sunny day." else "Dzisiaj jest słoneczny dzień."
            val before = SystemClock.elapsedRealtime()
            validate(checkNotNull(voice.generate(phrase, language, 1.15f, other)), "gpuAlternate", SystemClock.elapsedRealtime() - before)
        }
    }

    @Test
    fun cachedGpuPlaybackUsesTheService() {
        if (!hasGpuVoice(context, model)) {
            QnnSessions(context, model, settings.numThreads, TtsSynthesisBackend.GPU).use { it.open() }
        }
        check(hasGpuVoice(context, model))
        val cpu = object : NeuralTtsEngine {
            override val supportedModels = setOf(model)
            override fun prepare(model: TtsModel, settings: TtsAdvancedSettings) = error("Unexpected CPU preparation")
            override fun generate(
                model: TtsModel,
                text: String,
                speed: Float,
                language: String,
                settings: TtsAdvancedSettings
            ): TtsAudio = error("Unexpected CPU fallback")
            override fun release() = Unit
        }
        runPlayback(AcceleratedTtsEngine(context, cpu, INpuSpeech.BACKEND_GPU), TtsSynthesisBackend.GPU)
    }

    @Test
    fun benchmarkSelectsBestBackend() {
        var saved: TtsBackendPreference? = null
        val preferences = object : TtsPreferences {
            override fun getTtsModel() = model
            override fun setTtsModel(model: TtsModel) = Unit
            override fun getTtsModelForLanguage(language: String) = model
            override fun getTtsLanguageOverrides() = emptyMap<String, TtsModel>()
            override fun setTtsLanguageOverride(language: String, model: TtsModel?) = Unit
            override fun getTtsSpeed() = 1f
            override fun setTtsSpeed(speed: Float) = Unit
            override fun getTtsAdvancedSettings() = settings
            override fun setTtsAdvancedSettings(settings: TtsAdvancedSettings) = Unit
            override fun getTtsBackendPreference() = saved ?: TtsBackendPreference.AUTO
            override fun setTtsBackendPreference(preference: TtsBackendPreference) {
                saved = preference
            }
        }
        val runner = TtsBackendBenchmarkRunner(context, manager(), preferences)
        val outcome = runBlocking { runner.benchmark(model) }
        assertTrue(outcome.measurements.isNotEmpty())
        assertEquals(outcome.recommended, saved)
        status("recommended=${outcome.recommended}")
        outcome.measurements.forEach {
            status("bench backend=${it.backend} startupMs=${it.startupMs} wpm=${it.wordsPerMinute} effWpm=${it.effectiveWordsPerMinute}")
        }
    }

    @Test
    fun originalSherpaStillWorks() {
        runPlayback(SherpaTtsEngine(manager()), TtsSynthesisBackend.CPU)
    }

    private fun manager() = TtsModelManager(context, OkHttpClient())

    private fun runPlayback(engine: NeuralTtsEngine, expected: TtsSynthesisBackend) {
        val label = when (expected) {
            TtsSynthesisBackend.NPU -> "service"
            TtsSynthesisBackend.GPU -> "gpu"
            TtsSynthesisBackend.CPU -> "cpu"
        }
        val power = checkNotNull(context.getSystemService(PowerManager::class.java))
        val wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hreader:tts-benchmark")
        status("$label interactive=${power.isInteractive} powerSave=${power.isPowerSaveMode}")
        wakeLock.acquire(180_000L)
        try {
            val start = SystemClock.elapsedRealtime()
            engine.prepare(model, settings)
            val extra = arguments.getString("runs")?.toIntOrNull()?.coerceIn(1, 6) ?: 2
            if (arguments.getString("article") == "true") {
                measureArticle(engine, label, power, extra)
                return
            }
            val meter = TtsSynthesisMeter()
            repeat(extra + 1) { index ->
                val before = SystemClock.elapsedRealtime()
                val audio = engine.generate(model, text, 1f, language, settings)
                val end = SystemClock.elapsedRealtime()
                val synthesis = meter.record(audio.backend, text, language, (end - before) * 1_000_000L)
                assertEquals(expected, synthesis.backend)
                assertTrue(checkNotNull(synthesis.wordsPerMinute) > 0)
                status("backend=${synthesis.backend} wordsPerMinute=${synthesis.wordsPerMinute}")
                assertEquals(model.sampleRate, audio.sampleRate)
                if (index == 0) status("$label prepareMs=${before - start} firstGenerateMs=${end - before}")
                validate(audio.samples, "$label$index", end - if (index == 0) start else before)
            }
        } finally {
            if (wakeLock.isHeld) wakeLock.release()
            engine.release()
        }
    }

    private fun measureArticle(engine: NeuralTtsEngine, label: String, power: PowerManager, runs: Int) {
        val segments = TtsEngineBenchmarkTest.segments(model, language)
        val words = segments.sumOf { speechWordCount(it.text, language) }
        val first = engine.generate(model, segments.first().text, 1f, language, settings)
        check(first.samples.isNotEmpty())
        repeat(runs) { trial ->
            check(power.currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE)
            val start = SystemClock.elapsedRealtime()
            var count = 0
            for (segment in segments) {
                val audio = engine.generate(model, segment.text, 1f, language, settings)
                check(audio.sampleRate == model.sampleRate && audio.samples.isNotEmpty())
                count += audio.samples.size
            }
            val elapsed = SystemClock.elapsedRealtime() - start
            status(
                "$label article=$trial words=$words segments=${segments.size} samples=$count " +
                    "ms=$elapsed thermal=${power.currentThermalStatus}"
            )
        }
    }

    private fun validate(audio: FloatArray, label: String, ms: Long) {
        val power = checkNotNull(context.getSystemService(PowerManager::class.java))
        val peak = audio.maxOf { abs(it) }
        status("$label samples=${audio.size} peak=$peak ms=$ms thermal=${power.currentThermalStatus}")
        assertTrue(audio.size in model.sampleRate / 4..model.sampleRate * 30)
        assertTrue(audio.all { it.isFinite() } && peak in 0.001f..5f)
        if (arguments.getString("capture") == "true") {
            val buffer = ByteBuffer.allocate(audio.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            buffer.asFloatBuffer().put(audio)
            context.cacheDir.resolve("${model.name}-$label.f32").writeBytes(buffer.array())
        }
    }

    private fun status(message: String) {
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "${model.name} $message\n") })
    }
}
