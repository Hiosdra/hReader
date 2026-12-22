package com.hiosdra.hreader.adapter.ai.embedding

import com.google.ai.edge.localagents.rag.models.proto.EmbedText
import com.google.ai.edge.localagents.rag.models.proto.TextEmbeddingRequest
import org.junit.Assert.assertEquals
import org.junit.Test

class EmbeddingRuntimeTest {
    @Test
    fun embeddingRequestsSerializeWithTheBundledProtobufRuntime() {
        val text = EmbedText.newBuilder()
            .setText("Example headline")
            .setTask(EmbedText.TaskType.CLUSTERING)
            .setIsQuery(true)
            .build()
        val bytes = TextEmbeddingRequest.newBuilder().addEmbedTexts(text).build().toByteArray()

        assertEquals("Example headline", TextEmbeddingRequest.parseFrom(bytes).getEmbedTexts(0).text)
    }
}
