package com.hiosdra.hreader.core.application.port.out

import java.time.Instant

interface InterestProfileStore {
    suspend fun captureDeepReads(since: Instant, modelId: String): Int
    suspend fun signals(modelId: String): List<FloatArray>
}
