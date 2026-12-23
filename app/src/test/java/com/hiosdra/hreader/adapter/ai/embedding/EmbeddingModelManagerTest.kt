package com.hiosdra.hreader.adapter.ai.embedding

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class EmbeddingModelManagerTest {
    private val model = "model weights".toByteArray()
    private val tokenizer = "tokens".toByteArray()
    private val files = listOf(descriptor("model.tflite", model), descriptor("tokens.model", tokenizer))
    private val requests = mutableListOf<Request>()
    private val served = mutableMapOf("model.tflite" to model, "tokens.model" to tokenizer)
    private var status: Int? = null
    private var honoursRange = true
    private lateinit var directory: File

    @Before
    fun setUp() {
        directory = File(RuntimeEnvironment.getApplication().noBackupFilesDir, "embedding_model")
        directory.deleteRecursively()
    }

    @Test
    fun `downloads both files once and leaves no partial files`() = runBlocking {
        val manager = manager()
        assertFalse(manager.isInstalled())

        manager.download()
        manager.download()

        assertTrue(manager.isInstalled())
        assertEquals("model weights", File(manager.path(files.first())).readText())
        assertEquals(listOf("model.tflite", "tokens.model"), requests.map { it.url.pathSegments.last() })
        assertEquals(setOf("model.tflite", "tokens.model"), directory.list().orEmpty().toSet())
    }

    @Test
    fun `files copied by an earlier version are used without a download`() = runBlocking {
        directory.mkdirs()
        File(directory, "model.tflite").writeBytes(model)
        File(directory, "tokens.model").writeBytes(tokenizer)
        val manager = manager()

        manager.download()

        assertTrue(manager.isInstalled())
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `an interrupted download continues where it stopped`() = runBlocking {
        writePartial("model")
        val manager = manager()

        manager.download()

        assertEquals("bytes=5-", requests.first().header("Range"))
        assertEquals("model weights", File(manager.path(files.first())).readText())
    }

    @Test
    fun `a server that ignores the range starts the file again`() = runBlocking {
        writePartial("model")
        honoursRange = false
        val manager = manager()

        manager.download()

        assertEquals("model weights", File(manager.path(files.first())).readText())
    }

    @Test
    fun `a file with the wrong checksum is discarded`() = runBlocking {
        served["model.tflite"] = "MODEL WEIGHTS".toByteArray()
        val manager = manager()

        val failure = runCatching { manager.download() }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertFalse(manager.isInstalled())
        assertTrue(directory.list().orEmpty().isEmpty())
    }

    @Test
    fun `a short response keeps its bytes for the next attempt`() = runBlocking {
        served["model.tflite"] = "model".toByteArray()

        val failure = runCatching { manager().download() }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertEquals("model", File(directory, "model.tflite.part").readText())
    }

    @Test
    fun `an unavailable server is retryable and a missing file is not`() = runBlocking {
        status = 503
        assertTrue(runCatching { manager().download() }.exceptionOrNull() is IOException)
        status = 404
        assertTrue(runCatching { manager().download() }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `only phones with the native runtime are supported`() {
        assertTrue(manager().isSupported())
        assertFalse(manager(abis = listOf("armeabi-v7a")).isSupported())
    }

    private fun writePartial(text: String) {
        directory.mkdirs()
        File(directory, "model.tflite.part").writeText(text)
    }

    private fun manager(abis: List<String> = listOf("arm64-v8a", "armeabi-v7a")) = EmbeddingModelManager(
        RuntimeEnvironment.getApplication(),
        OkHttpClient.Builder().addInterceptor { respond(it.request()) }.build(),
        files,
        abis
    )

    private fun respond(request: Request): Response {
        requests += request
        val body = served.getValue(request.url.pathSegments.last())
        val offset = request.header("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
            ?.takeIf { honoursRange }
        return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("")
            .code(status ?: if (offset == null) 200 else 206)
            .body(body.drop(offset ?: 0).toByteArray().toResponseBody())
            .build()
    }

    private fun descriptor(name: String, bytes: ByteArray) = EmbeddingModelFile(
        name, bytes.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    )
}
