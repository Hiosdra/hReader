package com.hiosdra.hreader.core.application.port.out

interface TextEmbedder {
    val modelId: String
    fun isAvailable(): Boolean
    suspend fun embed(text: String): Result<FloatArray>
}
