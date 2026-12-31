package com.hiosdra.hreader.core.application.usecase.story

import com.hiosdra.hreader.core.application.port.out.SmartFeaturesPreferences
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.story.StoryArticle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class RelatedSourcesUseCase(
    private val stories: StoryStore,
    private val smartFeatures: SmartFeaturesPreferences
) {
    fun observeOtherSources(entryId: Long): Flow<List<StoryArticle>> =
        observeStory(entryId).map { story -> story.filter { it.id != entryId } }

    suspend fun storyArticleIds(entryId: Long): List<Long> {
        val ids = observeStory(entryId).first().map { it.id }
        return if (entryId in ids) ids else listOf(entryId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeStory(entryId: Long): Flow<List<StoryArticle>> =
        smartFeatures.observeSmartFeaturesEnabled().flatMapLatest { enabled ->
            if (enabled) stories.observeStoryArticles(entryId) else flowOf(emptyList())
        }
}
