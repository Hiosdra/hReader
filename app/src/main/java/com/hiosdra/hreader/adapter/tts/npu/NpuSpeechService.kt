package com.hiosdra.hreader.adapter.tts.npu

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.os.SharedMemory
import android.util.Log
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.nio.ByteOrder

internal class NpuSpeechService : Service() {
    private var sessions: QnnSessions? = null
    private var active: TtsModel? = null
    private var activeThreads = 0
    private var activeBackend: TtsSynthesisBackend? = null
    private var voice: NpuVoice? = null
    @Volatile private var destroyed = false

    private val binder = object : INpuSpeech.Stub() {
        override fun prepare(model: String, threads: Int, preload: Boolean, backend: Int): Int = synchronized(lock) {
            if (destroyed) return INpuSpeech.SKIPPED
            if (active?.name == model && activeThreads == threads && matchesBackend(backend)) {
                return readyCode(checkNotNull(activeBackend))
            }
            if (preload && active != null) return INpuSpeech.SKIPPED
            releaseVoice()
            val selected = TtsModel.valueOf(model)
            val candidates = backendCandidates(backend)
            var unavailable = false
            for (candidate in candidates) {
                try {
                    val opened = QnnSessions(this@NpuSpeechService, selected, threads, candidate)
                    voice = opened.open()
                    sessions = opened
                    active = selected
                    activeThreads = threads
                    activeBackend = candidate
                    return readyCode(candidate)
                } catch (failure: HtpUnavailable) {
                    unavailable = true
                    logFailure("Checking $candidate", failure.cause ?: failure)
                } catch (failure: Throwable) {
                    logFailure("Opening $model on $candidate", failure)
                    if (candidate == candidates.last()) return INpuSpeech.VOICE_FAILED
                }
            }
            return if (unavailable) INpuSpeech.HTP_UNAVAILABLE else INpuSpeech.VOICE_FAILED
        }

        override fun generate(
            model: String,
            text: String,
            language: String,
            speed: Float,
            speaker: Int,
            steps: Int,
            silence: Float,
            noise: Float,
            durationNoise: Float,
            audio: SharedMemory
        ): Int = audio.use { output ->
            synchronized(lock) {
                if (destroyed || active?.name != model || speed <= 0f || text.isBlank()) return 0
                val settings = TtsAdvancedSettings(
                    supertonicSpeaker = speaker,
                    kokoroSpeaker = speaker,
                    supertonicSteps = steps,
                    silenceScale = silence,
                    vitsNoiseScale = noise,
                    vitsDurationNoiseScale = durationNoise
                )
                try {
                    val samples = voice?.generate(text, language, speed, settings) ?: return 0
                    if (samples.isEmpty() || samples.size > output.size / Float.SIZE_BYTES) return 0
                    if (samples.any { !it.isFinite() } || samples.all { it == 0f }) return 0
                    val buffer = output.mapReadWrite()
                    try {
                        buffer.order(ByteOrder.nativeOrder()).asFloatBuffer().put(samples)
                    } finally {
                        SharedMemory.unmap(buffer)
                    }
                    samples.size
                } catch (failure: Throwable) {
                    logFailure("Generating $model", failure)
                    releaseVoice()
                    -1
                }
            }
        }
    }

    override fun onBind(intent: Intent): IBinder = binder

    override fun onDestroy() {
        destroyed = true
        CoroutineScope(Dispatchers.IO).launch { synchronized(lock) { releaseVoice() } }
        super.onDestroy()
    }

    private fun backendCandidates(backend: Int): List<TtsSynthesisBackend> = when (backend) {
        INpuSpeech.BACKEND_NPU -> listOf(TtsSynthesisBackend.NPU)
        INpuSpeech.BACKEND_GPU -> listOf(TtsSynthesisBackend.GPU)
        else -> buildList {
            val power = getSystemService(PowerManager::class.java)
            if (power != null && Snapdragon.isCandidate(power)) add(TtsSynthesisBackend.NPU)
            add(TtsSynthesisBackend.GPU)
        }
    }

    private fun matchesBackend(requested: Int): Boolean = when (requested) {
        INpuSpeech.BACKEND_NPU -> activeBackend == TtsSynthesisBackend.NPU
        INpuSpeech.BACKEND_GPU -> activeBackend == TtsSynthesisBackend.GPU
        else -> activeBackend != null
    }

    private fun readyCode(backend: TtsSynthesisBackend): Int =
        if (backend == TtsSynthesisBackend.GPU) INpuSpeech.READY_GPU else INpuSpeech.READY

    private fun releaseVoice() {
        active = null
        activeBackend = null
        voice = null
        sessions?.close()
        sessions = null
    }

    private fun logFailure(operation: String, failure: Throwable) {
        Log.w("NpuSpeech", "$operation failed (${failure.javaClass.simpleName})")
    }

    private companion object {
        val lock = Any()
    }
}
