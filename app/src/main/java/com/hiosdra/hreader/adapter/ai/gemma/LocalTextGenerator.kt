package com.hiosdra.hreader.adapter.ai.gemma

interface LocalTextGenerator {
    suspend fun generate(
        systemPrompt: String,
        userPrompt: String,
        maxOutputTokens: Int,
        temperature: Double,
        onDelta: suspend (String) -> Unit = {}
    ): Result<String>
}
