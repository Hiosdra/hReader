package com.hiosdra.hreader.adapter.tts.npu

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtHardwareDevice
import ai.onnxruntime.OrtSession
import android.content.Context
import android.os.Build
import android.os.StatFs
import android.system.Os
import com.hiosdra.hreader.adapter.tts.TtsModelPackageCatalog
import com.hiosdra.hreader.adapter.tts.isComplete
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import com.hiosdra.hreader.core.application.tts.TtsModel
import android.os.PowerManager
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal fun npuCache(context: Context, model: TtsModel): File =
    File(context.cacheDir, "tts_npu/" + TtsModelPackageCatalog.directoryName(model))

internal fun gpuCache(context: Context, model: TtsModel): File =
    File(context.cacheDir, "tts_gpu/" + TtsModelPackageCatalog.directoryName(model))

internal fun clearAcceleratorCache(context: Context, model: TtsModel) {
    npuCache(context, model).deleteRecursively()
    gpuCache(context, model).deleteRecursively()
}

private fun graphVersion(model: TtsModel): Int = if (model == TtsModel.KOKORO) 2 else 1

private fun npuVersion(context: Context, model: TtsModel): String = buildString {
    val artifact = checkNotNull(TtsModelPackageCatalog.packageFor(model))
    val source = File(context.filesDir, "tts_models/${artifact.directoryName}")
    appendLine("${graphVersion(model)}/1.32.0/2.9.0/2.53.0")
    appendLine(Build.FINGERPRINT)
    appendLine(artifact.archive?.sha256.orEmpty())
    artifact.files.forEach { appendLine(it.sha256) }
    artifact.requiredFiles.forEach { name ->
        val file = source.resolve(name)
        appendLine("$name ${file.length()} ${file.lastModified()}")
    }
}

private fun File.cacheManifest(version: String): String = buildString {
    append(version)
    listFiles().orEmpty().filter { it.isFile && it.name != "ready" }.sortedBy { it.name }.forEach {
        appendLine("${it.name} ${it.length()} ${it.lastModified()}")
    }
}

internal fun File.matchesVoice(version: String): Boolean {
    val marker = resolve("ready")
    if (!marker.isFile) return false
    val expected = cacheManifest(version)
    return try {
        expected != version && marker.length() == expected.toByteArray().size.toLong() && marker.readText() == expected
    } catch (_: IOException) {
        false
    }
}

internal fun File.markVoiceReady(version: String) {
    val snapshot = cacheManifest(version)
    check(snapshot != version)
    val pending = resolve("ready.tmp")
    pending.writeText(snapshot)
    Files.move(
        pending.toPath(),
        resolve("ready").toPath(),
        StandardCopyOption.ATOMIC_MOVE,
        StandardCopyOption.REPLACE_EXISTING
    )
}

internal fun hasCompiledVoice(context: Context, model: TtsModel): Boolean =
    npuCache(context, model).matchesVoice(npuVersion(context, model))

internal fun hasGpuVoice(context: Context, model: TtsModel): Boolean =
    gpuCache(context, model).matchesVoice(npuVersion(context, model))

internal fun hasPreparedVoice(context: Context, model: TtsModel, backend: Int = INpuSpeech.BACKEND_AUTO): Boolean =
    when (backend) {
        INpuSpeech.BACKEND_NPU -> hasCompiledVoice(context, model)
        INpuSpeech.BACKEND_GPU -> hasGpuVoice(context, model)
        else -> {
            val power = context.getSystemService(PowerManager::class.java)
            if (power != null && Snapdragon.isCandidate(power)) {
                hasCompiledVoice(context, model) || hasGpuVoice(context, model)
            } else {
                hasGpuVoice(context, model)
            }
        }
    }

internal class QnnSessions(
    private val context: Context,
    private val model: TtsModel,
    private val threads: Int,
    private val backend: TtsSynthesisBackend = TtsSynthesisBackend.NPU
) : AutoCloseable {
    private val artifact = checkNotNull(TtsModelPackageCatalog.packageFor(model))
    val source = File(context.filesDir, "tts_models/${artifact.directoryName}")
    val compilesContext: Boolean get() = backend == TtsSynthesisBackend.NPU
    private val cache = if (compilesContext) npuCache(context, model) else gpuCache(context, model)
    private val resources = ArrayDeque<AutoCloseable>()
    private var qnnRuntime: QnnRuntime? = null
    private var webGpuRuntime: WebGpuRuntime? = null
    private val environment: OrtEnvironment
        get() = qnnRuntime?.environment ?: checkNotNull(webGpuRuntime).environment
    private val temporary = mutableSetOf<File>()
    private val inputs = mutableMapOf<File, GraphSource>()
    var cached = false
        private set

    fun open(): NpuVoice {
        check(artifact.isComplete(source))
        val version = npuVersion(context, model)
        cached = cache.matchesVoice(version)
        if (compilesContext) {
            qnnRuntime = QnnRuntime.get(context, cached)
        } else {
            webGpuRuntime = WebGpuRuntime.get(context, cached)
        }
        val requiredSpace = if (compilesContext) MIN_PREPARATION_SPACE else MIN_GPU_PREPARATION_SPACE
        if (!cached) {
            cache.deleteRecursively()
            check(StatFs(context.cacheDir.path).availableBytes > requiredSpace)
            check(cache.mkdirs())
        }
        try {
            val voice = when (model) {
                TtsModel.COQUI_PL_MAI_FEMALE -> CoquiVoice(this)
                TtsModel.KOKORO -> KokoroVoice(this)
                TtsModel.SUPERTONIC -> SupertonicVoice(this)
                else -> error("Unsupported model")
            }
            if (!cached) {
                check(artifact.isComplete(source) && npuVersion(context, model) == version)
                temporary.forEach { check(it.delete()) }
                cache.markVoiceReady(version)
            }
            return voice
        } catch (failure: Throwable) {
            cache.deleteRecursively()
            close()
            throw failure
        } finally {
            inputs.values.forEach(GraphSource::close)
            inputs.clear()
        }
    }

    fun graph(name: String, from: String = "model.onnx", keep: Boolean = true): File {
        val target = cache.resolve("$name.onnx")
        if (cached) return target
        if (!keep && compilesContext) temporary.add(target)
        val input = source.resolve(from)
        val original = inputs.getOrPut(input) { GraphSource(input) }
        original.applyRecipe(context.assets.open("npu/$name.recipe"), target)
        return target
    }

    fun original(name: String, hash: String): File {
        val file = source.resolve(name)
        if (!cached) {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { stream ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            check(digest.digest().joinToString("") { "%02x".format(it) } == hash)
        }
        return file
    }

    fun cpu(name: String): OrtSession {
        val options = own(sessionOptions(threads))
        return own(environment.createSession(graph(name).path, options))
    }

    fun gpuOriginal(from: String = "model.onnx"): OrtSession {
        val options = own(sessionOptions(threads))
        checkNotNull(webGpuRuntime).configure(options)
        return own(environment.createSession(source.resolve(from).path, options))
    }

    fun htp(name: String, graph: File, vararg dimensions: Pair<String, Int>): OrtSession {
        if (!compilesContext) {
            val options = own(sessionOptions(threads))
            dimensions.forEach { (key, value) -> options.setSymbolicDimensionValue(key, value.toLong()) }
            checkNotNull(webGpuRuntime).configure(options)
            return own(environment.createSession(graph.path, options))
        }
        val compiled = cache.resolve("$name.ctx.onnx")
        val options = own(sessionOptions(1))
        if (!cached) {
            dimensions.forEach { (key, value) -> options.setSymbolicDimensionValue(key, value.toLong()) }
            options.addConfigEntry("ep.context_enable", "1")
            options.addConfigEntry("ep.context_embed_mode", "0")
            options.addConfigEntry("ep.context_file_path", compiled.absolutePath)
        }
        checkNotNull(qnnRuntime).configureHtp(options, cached)
        val session = own(environment.createSession((if (cached) compiled else graph).path, options))
        check(compiled.length() > 0 && cache.resolve("$name.ctx_qnn.bin").length() > 0)
        return session
    }

    fun <T : AutoCloseable> own(item: T): T = item.also(resources::addFirst)

    override fun close() {
        while (resources.isNotEmpty()) {
            try {
                resources.removeFirst().close()
            } catch (_: Exception) {
                continue
            }
        }
    }

    private companion object {
        const val MIN_PREPARATION_SPACE = 1024L * 1024 * 1024
        const val MIN_GPU_PREPARATION_SPACE = 256L * 1024 * 1024
    }
}

private fun sessionOptions(count: Int) = OrtSession.SessionOptions().apply {
    setIntraOpNumThreads(count)
    setInterOpNumThreads(1)
    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    addConfigEntry("session.intra_op.allow_spinning", "0")
}

internal class HtpUnavailable(cause: Throwable) : Exception(cause)

private class QnnRuntime(directory: String) {
    val environment = OrtEnvironment.getEnvironment().apply {
        setTelemetry(false)
        Os.setenv(
            "ADSP_LIBRARY_PATH",
            "$directory;/vendor/lib/rfsa/adsp;/vendor/dsp;/system/lib/rfsa/adsp;/dsp",
            true
        )
        registerExecutionProviderLibrary(PROVIDER, "$directory/libonnxruntime_providers_qnn.so")
    }
    private val device = environment.epDevices.first {
        it.epName == PROVIDER && it.device.type == OrtHardwareDevice.OrtHardwareDeviceType.NPU
    }
    private val options = mapOf(
        "backend_path" to "$directory/libQnnHtp.so",
        "enable_htp_fp16_precision" to "1",
        "htp_performance_mode" to "sustained_high_performance",
        "offload_graph_io_quantization" to "0"
    )
    private val cachedOptions = options + ("htp_context_init_acceleration" to "1")
    private var verified = false

    fun configureHtp(session: OrtSession.SessionOptions, cached: Boolean) {
        session.addConfigEntry("session.disable_cpu_ep_fallback", "1")
        session.addExecutionProvider(listOf(device), if (cached) cachedOptions else options)
    }

    private fun verifyHtp(context: Context) {
        if (verified) return
        val graph = context.assets.open("npu/htp.probe").use { it.readBytes() }
        sessionOptions(1).use { options ->
            configureHtp(options, cached = false)
            environment.createSession(graph, options).use { session ->
                Tensors().use { tensors ->
                    val x = HtpProbe.input()
                    val result = tensors.run(session, "x" to tensors.floats(x, 1, x.size)).tensor().samples()
                    check(HtpProbe.accepts(result))
                }
            }
        }
        verified = true
    }

    companion object {
        private const val PROVIDER = "QNNExecutionProvider"
        private var instance: QnnRuntime? = null

        @Synchronized
        fun get(context: Context, cached: Boolean): QnnRuntime = try {
            val runtime = instance ?: QnnRuntime(context.applicationInfo.nativeLibraryDir).also { instance = it }
            if (!cached) runtime.verifyHtp(context)
            runtime
        } catch (failure: Throwable) {
            throw HtpUnavailable(failure)
        }
    }
}

private class WebGpuRuntime {
    val environment = OrtEnvironment.getEnvironment().apply { setTelemetry(false) }
    private var verified = false

    fun configure(session: OrtSession.SessionOptions) {
        session.addWebGPU(emptyMap())
    }

    private fun verify(context: Context) {
        if (verified) return
        val graph = context.assets.open("npu/htp.probe").use { it.readBytes() }
        sessionOptions(1).use { options ->
            options.addConfigEntry("session.disable_cpu_ep_fallback", "1")
            configure(options)
            environment.createSession(graph, options).use { session ->
                Tensors().use { tensors ->
                    val x = HtpProbe.input()
                    val result = tensors.run(session, "x" to tensors.floats(x, 1, x.size)).tensor().samples()
                    check(HtpProbe.accepts(result))
                }
            }
        }
        verified = true
    }

    companion object {
        private var instance: WebGpuRuntime? = null

        @Synchronized
        fun get(context: Context, cached: Boolean): WebGpuRuntime = try {
            val runtime = instance ?: WebGpuRuntime().also { instance = it }
            if (!cached) runtime.verify(context)
            runtime
        } catch (failure: Throwable) {
            throw HtpUnavailable(failure)
        }
    }
}
