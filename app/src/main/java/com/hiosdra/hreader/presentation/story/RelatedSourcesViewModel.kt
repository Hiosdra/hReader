package com.hiosdra.hreader.presentation.story

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.core.application.story.StoryArticle
import com.hiosdra.hreader.core.application.usecase.story.RelatedSourcesUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

private const val KEY_ARTICLE_ID = "related_sources_article_id"

@OptIn(ExperimentalCoroutinesApi::class)
class RelatedSourcesViewModel(
    private val relatedSources: RelatedSourcesUseCase,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    val sources: StateFlow<List<StoryArticle>> = savedStateHandle
        .getStateFlow<Long?>(KEY_ARTICLE_ID, null)
        .flatMapLatest { articleId -> if (articleId == null) flowOf(emptyList()) else observe(articleId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyList())

    fun show(articleId: Long) {
        savedStateHandle[KEY_ARTICLE_ID] = articleId
    }

    fun dismiss() {
        savedStateHandle[KEY_ARTICLE_ID] = null
    }

    private fun observe(articleId: Long) = relatedSources.observeOtherSources(articleId)
        .onEach { sources -> if (sources.isEmpty()) dismiss() }
}
