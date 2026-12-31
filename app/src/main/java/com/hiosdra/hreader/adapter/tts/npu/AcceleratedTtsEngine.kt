package com.hiosdra.hreader.adapter.tts.npu

import android.content.Context
import com.hiosdra.hreader.adapter.tts.NeuralTtsEngine
import com.hiosdra.hreader.adapter.tts.TtsAudio
import com.hiosdra.hreader.core.application.port.out.TtsPreferences
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsBackendPreference
import com.hiosdra.hreader.core.application.tts.TtsModel

internal class AcceleratedTtsEngine(
    private val context: Context,
    private val cpu: NeuralTtsEngine,
    private val backend: Int? = null,
    private val preferences: TtsPreferences? = null
) : NeuralTtsEngine {
    override val supportedModels = cpu.supportedModels
    private var selected: Triple<TtsModel, Int, Int>? = null
    private var connection: NpuConnection? = null
    private var cpuLoaded = false
    private var compileAfterFirstSegment = false

    @Synchronized
    override fun prepare(model: TtsModel, settings: TtsAdvancedSettings) {
        val requested = requestedBackend()
        val key = Triple(model, settings.numThreads, requested)
        if (selected == key) return
        release()
        if (requested != BACKEND_CPU_ONLY && NpuConnection.supported(context, model)) {
            if (hasPreparedVoice(context, model, requested)) connect(model, settings.numThreads, requested)
            else compileAfterFirstSegment = true
        }
        if (connection == null) {
            cpuLoaded = true
            cpu.prepare(model, settings)
        }
        selected = key
    }

    @Synchronized
    override fun generate(
        model: TtsModel,
        text: String,
        speed: Float,
        language: String,
        settings: TtsAdvancedSettings
    ): TtsAudio {
        prepare(model, settings)
        val requested = requestedBackend()
        val audio = try {
            connection?.generate(text, language, speed, settings)
        } catch (_: Exception) {
            disconnect()
            null
        }
        if (audio == null) {
            cpuLoaded = true
            val result = cpu.generate(model, text, speed, language, settings)
            if (compileAfterFirstSegment) {
                compileAfterFirstSegment = false
                if (requested != BACKEND_CPU_ONLY && NpuConnection.supported(context, model)) {
                    connect(model, settings.numThreads, requested)
                }
            }
            val pending = connection?.preparation?.takeUnless { it.isCompleted }
            return if (pending == null) result else result.copy(npuPreparation = pending)
        }
        if (cpuLoaded) {
            cpu.release()
            cpuLoaded = false
        }
        return audio
    }

    @Synchronized
    override fun release() {
        disconnect()
        selected = null
        compileAfterFirstSegment = false
        if (cpuLoaded) cpu.release()
        cpuLoaded = false
    }

    private fun requestedBackend(): Int {
        backend?.let { return it }
        return when (preferences?.getTtsBackendPreference() ?: TtsBackendPreference.AUTO) {
            TtsBackendPreference.AUTO -> INpuSpeech.BACKEND_AUTO
            TtsBackendPreference.NPU -> INpuSpeech.BACKEND_NPU
            TtsBackendPreference.GPU -> INpuSpeech.BACKEND_GPU
            TtsBackendPreference.CPU -> BACKEND_CPU_ONLY
        }
    }

    private fun connect(model: TtsModel, threads: Int, requested: Int) {
        try {
            val candidate = NpuConnection(context, model, threads, backend = requested)
            if (candidate.bind()) connection = candidate
        } catch (_: Exception) {
            disconnect()
        }
    }

    private fun disconnect() {
        connection?.close()
        connection = null
    }

    private companion object {
        const val BACKEND_CPU_ONLY = -1
    }
}
