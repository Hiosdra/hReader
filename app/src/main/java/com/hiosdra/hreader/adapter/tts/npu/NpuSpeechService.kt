package com.hiosdra.hreader.adapter.tts.npu

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.SharedMemory
import android.util.Log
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
    private var voice: NpuVoice? = null
    @Volatile private var destroyed = false

    private val binder = object : INpuSpeech.Stub() {
        override fun prepare(model: String, threads: Int, preload: Boolean): Int = synchronized(lock) {
            if (destroyed) return INpuSpeech.SKIPPED
            if (active?.name == model && activeThreads == threads) return INpuSpeech.READY
            if (preload && active != null) return INpuSpeech.SKIPPED
            releaseVoice()
            val selected = TtsModel.valueOf(model)
            try {
                val opened = QnnSessions(this@NpuSpeechService, selected, threads)
                voice = opened.open()
                sessions = opened
                active = selected
                activeThreads = threads
                INpuSpeech.READY
            } catch (failure: HtpUnavailable) {
                logFailure("Checking HTP", failure.cause ?: failure)
                INpuSpeech.HTP_UNAVAILABLE
            } catch (failure: Throwable) {
                logFailure("Opening $model", failure)
                INpuSpeech.VOICE_FAILED
            }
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

    private fun releaseVoice() {
        active = null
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
