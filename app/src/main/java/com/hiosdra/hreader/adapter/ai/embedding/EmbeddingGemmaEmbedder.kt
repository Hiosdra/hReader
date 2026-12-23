package com.hiosdra.hreader.adapter.ai.embedding

import com.google.ai.edge.localagents.rag.models.EmbedData
import com.google.ai.edge.localagents.rag.models.EmbeddingRequest
import com.google.ai.edge.localagents.rag.models.GemmaEmbeddingModel
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class EmbeddingGemmaEmbedder(private val files: EmbeddingModelManager) : TextEmbedder {
    private val lock = Mutex()
    private var model: GemmaEmbeddingModel? = null

    override val modelId: String = "embeddinggemma-300m-seq256"

    override fun isAvailable(): Boolean = files.isSupported() && files.isInstalled()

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

    private fun load() = GemmaEmbeddingModel(files.path(EMBEDDING_MODEL), files.path(EMBEDDING_TOKENIZER), false)
}
