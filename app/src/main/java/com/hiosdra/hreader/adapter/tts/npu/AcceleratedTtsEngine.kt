package com.hiosdra.hreader.adapter.tts.npu

import android.content.Context
import com.hiosdra.hreader.adapter.tts.NeuralTtsEngine
import com.hiosdra.hreader.adapter.tts.TtsAudio
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel

internal class AcceleratedTtsEngine(
    private val context: Context,
    private val cpu: NeuralTtsEngine
) : NeuralTtsEngine {
    override val supportedModels = cpu.supportedModels
    private var selected: Pair<TtsModel, Int>? = null
    private var connection: NpuConnection? = null
    private var cpuLoaded = false
    private var compileAfterFirstSegment = false

    @Synchronized
    override fun prepare(model: TtsModel, settings: TtsAdvancedSettings) {
        val key = model to settings.numThreads
        if (selected == key) return
        release()
        if (NpuConnection.supported(context, model)) {
            if (hasCompiledVoice(context, model)) connect(model, settings.numThreads)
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
                if (NpuConnection.supported(context, model)) connect(model, settings.numThreads)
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

    private fun connect(model: TtsModel, threads: Int) {
        try {
            val candidate = NpuConnection(context, model, threads)
            if (candidate.bind()) connection = candidate
        } catch (_: Exception) {
            disconnect()
        }
    }

    private fun disconnect() {
        connection?.close()
        connection = null
    }
}
