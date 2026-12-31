package com.hiosdra.hreader.adapter.tts.npu

import android.app.Application
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.hiosdra.hreader.adapter.tts.NeuralTtsEngine
import com.hiosdra.hreader.adapter.tts.TtsAudio
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifySequence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowVMRuntime
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AcceleratedTtsEngineTest {
    @Test
    fun `the CPU preparation indicator ends as soon as binding fails`() {
        ShadowVMRuntime.setIs64Bit(true)
        ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        ShadowBuild.setHardware("qcom")
        val model = TtsModel.SUPERTONIC
        val settings = TtsAdvancedSettings()
        lateinit var failBinding: () -> Unit
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun bindService(service: Intent, flags: Int, executor: Executor, conn: ServiceConnection): Boolean {
                failBinding = { conn.onNullBinding(checkNotNull(service.component)) }
                return true
            }

            override fun unbindService(conn: ServiceConnection) = Unit
        }
        val cpu = mockk<NeuralTtsEngine>(relaxUnitFun = true) {
            every { supportedModels } returns setOf(model)
            every { generate(model, any(), 1f, "en", settings) } returns TtsAudio(floatArrayOf(0.5f), model.sampleRate)
        }
        val engine = AcceleratedTtsEngine(context, cpu)
        val first = engine.generate(model, "Hello.", 1f, "en", settings)
        assertEquals(TtsSynthesisBackend.CPU, first.backend)
        val pending = checkNotNull(first.npuPreparation)
        assertFalse(pending.isCompleted)
        failBinding()
        assertTrue(pending.isCompleted)
        val next = engine.generate(model, "Again.", 1f, "en", settings)
        assertEquals(TtsSynthesisBackend.CPU, next.backend)
        assertNull(next.npuPreparation)
        engine.release()
    }

    @Test
    fun `a failed hardware check keeps playback on CPU across new articles`() {
        ShadowVMRuntime.setIs64Bit(true)
        ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        ShadowBuild.setHardware("qcom")
        val model = TtsModel.KOKORO
        val settings = TtsAdvancedSettings()
        val remote = mockk<INpuSpeech> {
            every { prepare(model.name, settings.numThreads, false, INpuSpeech.BACKEND_AUTO) } returns INpuSpeech.HTP_UNAVAILABLE
        }
        val binder = mockk<IBinder> { every { queryLocalInterface(any()) } returns remote }
        var attempts = 0
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun bindService(service: Intent, flags: Int, executor: Executor, conn: ServiceConnection): Boolean {
                attempts++
                conn.onServiceConnected(checkNotNull(service.component), binder)
                return true
            }

            override fun unbindService(conn: ServiceConnection) = Unit
        }
        val audio = TtsAudio(floatArrayOf(0.5f), model.sampleRate)
        val cpu = mockk<NeuralTtsEngine>(relaxUnitFun = true) {
            every { supportedModels } returns setOf(model)
            every { generate(model, "Hello.", 1f, "en", settings) } returns audio
        }
        assertTrue(NpuConnection.supported(context, model))
        val engine = AcceleratedTtsEngine(context, cpu)
        repeat(2) {
            assertSame(audio, engine.generate(model, "Hello.", 1f, "en", settings))
            assertSame(audio, engine.generate(model, "Hello.", 1f, "en", settings))
            engine.release()
        }
        assertEquals(1, attempts)
        assertFalse(NpuConnection.supported(context, model))
        assertFalse(NpuConnection.supported(context, TtsModel.SUPERTONIC))
    }

    @Test
    fun `a non-Snapdragon arm64 device can connect to the GPU backend`() {
        ShadowVMRuntime.setIs64Bit(true)
        ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        ShadowBuild.setHardware("exynos2400")
        val model = TtsModel.SUPERTONIC
        val settings = TtsAdvancedSettings()
        val remote = mockk<INpuSpeech> {
            every { prepare(model.name, settings.numThreads, false, INpuSpeech.BACKEND_AUTO) } returns INpuSpeech.READY_GPU
        }
        val binder = mockk<IBinder> { every { queryLocalInterface(any()) } returns remote }
        var attempts = 0
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun bindService(service: Intent, flags: Int, executor: Executor, conn: ServiceConnection): Boolean {
                attempts++
                conn.onServiceConnected(checkNotNull(service.component), binder)
                return true
            }

            override fun unbindService(conn: ServiceConnection) = Unit
        }
        val audio = TtsAudio(floatArrayOf(0.5f), model.sampleRate)
        val cpu = mockk<NeuralTtsEngine>(relaxUnitFun = true) {
            every { supportedModels } returns setOf(model)
            every { generate(model, "Hello.", 1f, "en", settings) } returns audio
        }
        assertTrue(NpuConnection.supported(context, model))
        val engine = AcceleratedTtsEngine(context, cpu)
        val first = engine.generate(model, "Hello.", 1f, "en", settings)
        assertEquals(TtsSynthesisBackend.CPU, first.backend)
        assertEquals(1, attempts)
        assertNull(first.npuPreparation)
        engine.release()
    }

    @Test
    fun `a device without the supported chipset keeps the original playback lifecycle`() {
        val context = RuntimeEnvironment.getApplication()
        val first = TtsModel.SUPERTONIC
        assertFalse(NpuConnection.supported(context, first))
        val second = TtsModel.COQUI_PL_MAI_FEMALE
        val settings = TtsAdvancedSettings(supertonicSpeaker = 7)
        val audio = TtsAudio(floatArrayOf(0.5f), first.sampleRate)
        val cpu = mockk<NeuralTtsEngine>(relaxUnitFun = true) {
            every { supportedModels } returns setOf(first, second)
            every { generate(first, "Witaj.", 1.2f, "pl", settings) } returns audio
        }
        val engine = AcceleratedTtsEngine(context, cpu)
        engine.prepare(first, settings)
        assertSame(audio, engine.generate(first, "Witaj.", 1.2f, "pl", settings))
        engine.prepare(second, settings)
        engine.release()
        engine.release()
        verifySequence {
            cpu.supportedModels
            cpu.prepare(first, settings)
            cpu.generate(first, "Witaj.", 1.2f, "pl", settings)
            cpu.release()
            cpu.prepare(second, settings)
            cpu.release()
        }
    }
}
