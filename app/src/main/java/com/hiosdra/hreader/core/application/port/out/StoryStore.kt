package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.story.StoryArticle
import com.hiosdra.hreader.core.application.story.StoryCandidate
import com.hiosdra.hreader.core.application.story.StoryEmbedding
import com.hiosdra.hreader.core.application.story.StoryLink
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface StoryStore {
    suspend fun articlesMissingEmbedding(since: Instant, modelId: String, limit: Int): List<StoryCandidate>
    suspend fun saveEmbeddings(embeddings: Map<Long, FloatArray>, modelId: String, embeddedAt: Instant)
    suspend fun embeddingsSince(since: Instant, modelId: String): List<StoryEmbedding>
    suspend fun replaceLinks(windowEntryIds: List<Long>, links: List<StoryLink>)
    fun observeStoryArticles(entryId: Long): Flow<List<StoryArticle>>
    suspend fun deleteOrphans()
    suspend fun clear()
}
