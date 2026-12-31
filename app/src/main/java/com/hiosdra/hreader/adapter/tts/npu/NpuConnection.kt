package com.hiosdra.hreader.adapter.tts.npu

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.PowerManager
import android.os.SharedMemory
import android.os.SystemClock
import com.hiosdra.hreader.adapter.tts.TtsAudio
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.future.asDeferred
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

internal class NpuConnection(
    private val context: Context,
    private val model: TtsModel,
    private val threads: Int,
    private val preload: Boolean = false,
    private val backend: Int = INpuSpeech.BACKEND_AUTO
) : ServiceConnection, AutoCloseable {
    private val prepared = CompletableFuture<INpuSpeech?>()
    val preparation = prepared.thenApply { Unit }.asDeferred()
    private val closed = AtomicBoolean(false)
    private val power = context.getSystemService(PowerManager::class.java)
    private var cached = hasPreparedVoice(context, model, backend)
    @Volatile private var activeBackend = TtsSynthesisBackend.NPU

    fun bind(): Boolean {
        val intent = Intent(context, NpuSpeechService::class.java)
        if (!context.bindService(intent, Context.BIND_AUTO_CREATE, Dispatchers.IO.asExecutor(), this)) {
            close()
            return false
        }
        return true
    }

    suspend fun awaitReady(): Boolean = prepared.await() != null

    override fun onServiceConnected(name: ComponentName, service: IBinder) {
        if (closed.get() || prepared.isDone) return
        val remote = INpuSpeech.Stub.asInterface(service)
        try {
            when (remote.prepare(model.name, threads, preload, backend)) {
                INpuSpeech.READY -> {
                    activeBackend = TtsSynthesisBackend.NPU
                    prepared.complete(remote)
                }
                INpuSpeech.READY_GPU -> {
                    activeBackend = TtsSynthesisBackend.GPU
                    prepared.complete(remote)
                }
                INpuSpeech.SKIPPED -> close()
                INpuSpeech.HTP_UNAVAILABLE -> failed(deviceFailure = true)
                else -> failed()
            }
        } catch (_: Exception) {
            failed()
        }
    }

    override fun onServiceDisconnected(name: ComponentName) = failed()

    override fun onBindingDied(name: ComponentName) = close()

    override fun onNullBinding(name: ComponentName) = close()

    fun generate(text: String, language: String, speed: Float, settings: TtsAdvancedSettings): TtsAudio? {
        if (closed.get() || power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) return null
        val remote = if (cached) {
            cached = false
            try {
                prepared.get(3500, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                null
            }
        } else prepared.getNow(null)
        if (remote == null) return null
        val rate = model.sampleRate
        val speaker = when (model) {
            TtsModel.SUPERTONIC -> settings.supertonicSpeaker
            TtsModel.KOKORO -> settings.kokoroSpeaker
            else -> 0
        }
        SharedMemory.create("tts", 60 * rate * Float.SIZE_BYTES).use { audio ->
            val count = remote.generate(
                model.name, text, language, speed, speaker, settings.supertonicSteps, settings.silenceScale,
                settings.vitsNoiseScale, settings.vitsDurationNoiseScale, audio
            )
            if (count < 0) failed()
            if (count !in 1..audio.size / Float.SIZE_BYTES) return null
            val buffer = audio.mapReadOnly()
            try {
                val samples = FloatArray(count)
                buffer.order(ByteOrder.nativeOrder()).asFloatBuffer().get(samples)
                return TtsAudio(samples, rate, activeBackend)
            } finally {
                SharedMemory.unmap(buffer)
            }
        }
    }

    private fun failed(deviceFailure: Boolean = false) {
        if (!closed.get()) availability.failed(model, SystemClock.elapsedRealtime(), deviceFailure)
        close()
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            prepared.complete(null)
            try {
                context.unbindService(this)
            } catch (_: IllegalArgumentException) {
                return
            }
        }
    }

    companion object {
        private val availability = NpuAvailability()

        suspend fun afterDownload(context: Context, model: TtsModel) {
            if (!supported(context, model) || hasPreparedVoice(context, model)) return
            NpuConnection(context, model, 1, preload = true).use { connection ->
                connection.bind()
                withTimeoutOrNull(300_000L) { connection.prepared.await() }
            }
        }

        fun supported(context: Context, model: TtsModel): Boolean =
            availability.canTry(model, SystemClock.elapsedRealtime()) &&
                GpuDevice.isCandidate(context.getSystemService(PowerManager::class.java))
    }
}
