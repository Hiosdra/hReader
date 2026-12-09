package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.story.StoryCandidate
import java.time.Instant

interface InterestProfileStore {
    suspend fun deepReadsMissingEmbedding(since: Instant, modelId: String, limit: Int): List<StoryCandidate>
    suspend fun captureDeepReads(since: Instant, modelId: String): Int
    suspend fun signals(modelId: String): List<FloatArray>
    suspend fun signalCount(modelId: String): Int
}
