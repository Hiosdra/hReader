package com.hiosdra.hreader.core.application.usecase.story

import com.hiosdra.hreader.core.application.port.out.SmartFeaturesPreferences
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import com.hiosdra.hreader.core.application.story.STORY_TIME_WINDOW
import com.hiosdra.hreader.core.application.story.groupStories
import com.hiosdra.hreader.core.application.story.storyText
import com.hiosdra.hreader.core.application.story.truncateAndNormalize
import java.time.Clock
import java.time.Duration

private val STORY_LOOKBACK: Duration = STORY_TIME_WINDOW.multipliedBy(2)
private const val MAX_EMBEDDINGS_PER_RUN = 150

sealed interface StoryGroupingResult {
    data object Disabled : StoryGroupingResult
    data object ModelUnavailable : StoryGroupingResult
    data class Grouped(val embedded: Int, val linkedArticles: Int) : StoryGroupingResult
    data class Failed(val embedded: Int, val error: Throwable) : StoryGroupingResult
}

class StoryGroupingUseCase(
    private val store: StoryStore,
    private val embedder: TextEmbedder,
    private val smartFeatures: SmartFeaturesPreferences,
    private val clock: Clock = Clock.systemUTC()
) {
    suspend fun refresh(): StoryGroupingResult {
        if (!smartFeatures.readSmartFeaturesEnabled()) return StoryGroupingResult.Disabled
        if (!embedder.isAvailable()) return StoryGroupingResult.ModelUnavailable
        val now = clock.instant()
        val since = now.minus(STORY_LOOKBACK)
        store.deleteOrphans()
        val candidates = store.articlesMissingEmbedding(since, embedder.modelId, MAX_EMBEDDINGS_PER_RUN)
        val embedded = mutableMapOf<Long, FloatArray>()
        var failure: Throwable? = null
        for (candidate in candidates) {
            embedder.embed(storyText(candidate.title, candidate.preview))
                .onSuccess { embedded[candidate.entryId] = truncateAndNormalize(it) }
                .onFailure { failure = it }
            if (failure != null) break
        }
        if (!smartFeatures.areSmartFeaturesEnabled()) return StoryGroupingResult.Disabled
        if (embedded.isNotEmpty()) store.saveEmbeddings(embedded, embedder.modelId, now)
        failure?.let { return StoryGroupingResult.Failed(embedded.size, it) }
        if (candidates.isEmpty()) return StoryGroupingResult.Grouped(0, 0)
        val window = store.embeddingsSince(since, embedder.modelId)
        val links = groupStories(window)
        if (!smartFeatures.areSmartFeaturesEnabled()) return StoryGroupingResult.Disabled
        store.replaceLinks(window.map { it.entryId }, links)
        return StoryGroupingResult.Grouped(embedded.size, links.size)
    }
}
