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

data class StoryArticle(
    val id: Long,
    val title: String,
    val feedId: Long,
    val feedTitle: String,
    val publishedAt: Instant,
    val isRead: Boolean
)

data class StoryLink(
    val entryId: Long,
    val storyId: Long,
    val similarity: Float
)
