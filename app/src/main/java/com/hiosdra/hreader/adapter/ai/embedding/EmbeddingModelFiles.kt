package com.hiosdra.hreader.adapter.ai.embedding

internal data class EmbeddingModelFile(val name: String, val sizeBytes: Long, val sha256: String)

internal const val EMBEDDING_MODEL_BASE_URL =
    "https://github.com/Hiosdra/hReader/releases/download/embedding-model-v1"

internal val EMBEDDING_MODEL = EmbeddingModelFile(
    name = "embeddinggemma-300M_seq256_mixed-precision.tflite",
    sizeBytes = 179_131_736L,
    sha256 = "37115ef7bff76cd37dd86abe503ff511b1032bf85fc624a85c49c84899e92bc5"
)

internal val EMBEDDING_TOKENIZER = EmbeddingModelFile(
    name = "sentencepiece.model",
    sizeBytes = 4_683_319L,
    sha256 = "d6daa52d93d7aad10e8388bd526c4e501d914b47177398d1d9621f1fe48438c7"
)
