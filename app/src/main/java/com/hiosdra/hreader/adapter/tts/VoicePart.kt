package com.hiosdra.hreader.adapter.tts

import com.hiosdra.hreader.core.application.tts.TtsModel

internal data class VoicePart(
    val model: TtsModel,
    val sourceChunks: List<TtsChunk>
) {
    val chunks: List<TtsChunk> = sourceChunks
        .groupConsecutiveBy(TtsChunk::language)
        .flatMap { TtsTextProcessor.forModel(model, it, it.first().language) }
}

internal fun voiceParts(chunks: List<TtsChunk>, modelFor: (String) -> TtsModel): List<VoicePart> {
    val models = chunks.map(TtsChunk::language).distinct().associateWith(modelFor)
    return chunks.groupConsecutiveBy { models.getValue(it.language) }
        .map { VoicePart(models.getValue(it.first().language), it) }
}

private fun <T, K> List<T>.groupConsecutiveBy(key: (T) -> K): List<List<T>> {
    val groups = mutableListOf<MutableList<T>>()
    forEach { item ->
        val current = groups.lastOrNull()
        if (current != null && key(current.first()) == key(item)) current += item else groups += mutableListOf(item)
    }
    return groups
}
