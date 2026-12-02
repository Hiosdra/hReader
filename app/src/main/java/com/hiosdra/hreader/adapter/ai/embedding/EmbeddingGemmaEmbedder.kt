package com.hiosdra.hreader.adapter.ai.embedding

import android.content.Context
import com.google.ai.edge.localagents.rag.models.EmbedData
import com.google.ai.edge.localagents.rag.models.EmbeddingRequest
import com.google.ai.edge.localagents.rag.models.GemmaEmbeddingModel
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private const val ASSET_DIRECTORY = "embedding"
private const val MODEL_FILE = "embeddinggemma-300M_seq256_mixed-precision.tflite"
private const val TOKENIZER_FILE = "sentencepiece.model"
private const val INSTALLED_DIRECTORY = "embedding_model"

class EmbeddingGemmaEmbedder(context: Context) : TextEmbedder {
    private val appContext = context.applicationContext
    private val lock = Mutex()
    private var model: GemmaEmbeddingModel? = null

    override val modelId: String = "embeddinggemma-300m-seq256"

    override fun isAvailable(): Boolean = runCatching {
        appContext.assets.list(ASSET_DIRECTORY).orEmpty().toSet().containsAll(listOf(MODEL_FILE, TOKENIZER_FILE))
    }.getOrDefault(false)

    override suspend fun embed(text: String): Result<FloatArray> = withContext(Dispatchers.Default) {
        lock.withLock {
            runCatchingCancellable {
                val loaded = model ?: load().also { model = it }
                val request = EmbeddingRequest.create(
                    listOf(EmbedData.create(text, EmbedData.TaskType.CLUSTERING, true))
                )
                loaded.getEmbeddings(request).get().toFloatArray()
            }
        }
    }

    private fun load(): GemmaEmbeddingModel {
        val directory = File(appContext.noBackupFilesDir, INSTALLED_DIRECTORY).apply { mkdirs() }
        val modelFile = install(directory, MODEL_FILE)
        val tokenizerFile = install(directory, TOKENIZER_FILE)
        return GemmaEmbeddingModel(modelFile.absolutePath, tokenizerFile.absolutePath, false)
    }

    private fun install(directory: File, name: String): File {
        val target = File(directory, name)
        val expectedSize = appContext.assets.openFd("$ASSET_DIRECTORY/$name").use { it.length }
        if (target.isFile && target.length() == expectedSize) return target
        val partial = File(directory, "$name.part")
        appContext.assets.open("$ASSET_DIRECTORY/$name").use { input ->
            partial.outputStream().use { output -> input.copyTo(output) }
        }
        check(partial.renameTo(target)) { "Could not install $name" }
        return target
    }
}
