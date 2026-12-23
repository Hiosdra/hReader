package com.hiosdra.hreader.adapter.ai.embedding

import android.content.Context
import android.os.Build
import com.hiosdra.hreader.core.application.port.out.EmbeddingModelGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

private const val INSTALLED_DIRECTORY = "embedding_model"
private const val RUNTIME_ABI = "arm64-v8a"
private const val STORAGE_RESERVE_BYTES = 200_000_000L
private const val HTTP_OK = 200
private const val HTTP_PARTIAL = 206
private const val FIRST_SERVER_ERROR = 500

class EmbeddingModelManager internal constructor(
    context: Context,
    private val calls: Call.Factory,
    private val files: List<EmbeddingModelFile>,
    private val supportedAbis: List<String>
) : EmbeddingModelGateway {
    constructor(context: Context, client: OkHttpClient) : this(
        context,
        client.newBuilder().apply { interceptors().clear() }.build(),
        listOf(EMBEDDING_MODEL, EMBEDDING_TOKENIZER),
        Build.SUPPORTED_ABIS.toList()
    )

    private val directory = File(context.applicationContext.noBackupFilesDir, INSTALLED_DIRECTORY)
    private val lock = Mutex()

    override fun isSupported(): Boolean = RUNTIME_ABI in supportedAbis

    override fun isInstalled(): Boolean = files.all(::isInstalled)

    internal fun path(file: EmbeddingModelFile): String {
        check(isInstalled(file)) { "${file.name} is not installed" }
        return target(file).absolutePath
    }

    override suspend fun download() = withContext(Dispatchers.IO) {
        lock.withLock {
            check(directory.isDirectory || directory.mkdirs()) { "Could not create the embedding model directory" }
            files.filterNot(::isInstalled).forEach { install(it) }
        }
    }

    private suspend fun install(file: EmbeddingModelFile) {
        val partial = File(directory, "${file.name}.part")
        if (partial.length() > file.sizeBytes) partial.delete()
        if (partial.length() < file.sizeBytes) fetch(file, partial)
        if (partial.length() < file.sizeBytes) throw IOException("Download of ${file.name} is incomplete")
        if (partial.sha256() != file.sha256) {
            partial.delete()
            error("Unexpected checksum for ${file.name}")
        }
        check(partial.renameTo(target(file))) { "Could not install ${file.name}" }
    }

    private suspend fun fetch(file: EmbeddingModelFile, partial: File) {
        val offset = partial.length()
        check(directory.usableSpace >= file.sizeBytes - offset + STORAGE_RESERVE_BYTES) {
            "Not enough storage for ${file.name}"
        }
        val request = Request.Builder()
            .url("$EMBEDDING_MODEL_BASE_URL/${file.name}")
            .apply { if (offset > 0) header("Range", "bytes=$offset-") }
            .build()
        calls.newCall(request).execute().use { response ->
            if (response.code >= FIRST_SERVER_ERROR) throw IOException("${file.name} is unavailable (${response.code})")
            check(response.code == HTTP_OK || response.code == HTTP_PARTIAL) {
                "Could not download ${file.name} (${response.code})"
            }
            val append = response.code == HTTP_PARTIAL
            var written = if (append) offset else 0L
            response.body.byteStream().use { input ->
                FileOutputStream(partial, append).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        written += count
                        check(written <= file.sizeBytes) { "${file.name} is larger than expected" }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
        }
    }

    private fun isInstalled(file: EmbeddingModelFile): Boolean = target(file).length() == file.sizeBytes

    private fun target(file: EmbeddingModelFile) = File(directory, file.name)

    private suspend fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
