package com.hiosdra.hreader.core.application.story

import java.time.Instant

data class StoryCandidate(
    val entryId: Long,
    val feedUrl: String,
    val title: String,
    val preview: String?,
    val publishedAt: Instant
)

class StoryEmbedding(
    val entryId: Long,
    val feedUrl: String,
    val publishedAt: Instant,
    val vector: FloatArray
)

data class StoryLink(
    val entryId: Long,
    val storyId: Long,
    val similarity: Float
)
