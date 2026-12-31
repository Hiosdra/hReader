package com.hiosdra.hreader.presentation.article

import android.util.Log
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import com.hiosdra.hreader.core.application.port.out.ListDirection
import com.hiosdra.hreader.core.application.usecase.article.ArticleReaderUseCase
import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.presentation.text.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "ArticleListCoordinator"
private const val WINDOW_RADIUS = 50
private const val EXTEND_WITHIN = 10
private const val MAX_WINDOW_SIZE = 300

internal data class ArticleListSource(
    val query: ArticleListQuery,
    val startArticleId: Long,
    val storyOnly: Boolean = false,
)

private data class LoadedWindow(
    val ids: List<Long>,
    val startIndex: Int,
    val hasBefore: Boolean,
    val hasAfter: Boolean
)

internal class ArticleListCoordinator(
    private val reader: ArticleReaderUseCase,
    private val uiState: MutableStateFlow<ArticleUiState>,
    private val scope: CoroutineScope,
    private val onEntriesChanged: (Int) -> Unit
) {
    private var openJob: Job? = null
    private var extendJob: Job? = null
    private var opened = false
    private var query = ArticleListQuery()
    private val window = MutableStateFlow<LoadedWindow?>(null)

    fun open(source: ArticleListSource) {
        if (opened || openJob?.isActive == true) return
        query = source.query
        uiState.update {
            it.copy(
                navigation = it.navigation.copy(isLoading = true, error = null),
                ai = it.ai.copy(credibilityEnabled = reader.credibilityEnabled())
            )
        }
        openJob = scope.launch {
            runCatchingCancellable { resolve(source) }
                .onSuccess { found -> if (found) opened = true else fail(R.string.article_no_longer_available) }
                .onFailure {
                    Log.w(TAG, "Could not open the article list", it)
                    fail(R.string.article_load_error)
                }
            if (opened) observe(source.startArticleId)
        }
    }

    fun extendAround(index: Int) {
        val current = window.value ?: return
        if (extendJob?.isActive == true) return
        val direction = when {
            current.hasAfter && index >= current.ids.size - EXTEND_WITHIN -> ListDirection.AFTER
            current.hasBefore && index < EXTEND_WITHIN -> ListDirection.BEFORE
            else -> return
        }
        extendJob = scope.launch {
            runCatchingCancellable { extend(current, direction) }
                .onFailure { Log.w(TAG, "Could not load more of the article list", it) }
        }
    }

    private suspend fun resolve(source: ArticleListSource): Boolean {
        if (source.storyOnly) return resolveStory(source.startArticleId)
        val found = reader.getArticleListWindow(query, source.startArticleId, WINDOW_RADIUS)
        if (found.ids.isEmpty()) return false
        show(
            LoadedWindow(
                ids = found.ids,
                startIndex = found.windowStartIndex,
                hasBefore = found.windowStartIndex > 0,
                hasAfter = found.windowStartIndex + found.ids.size < found.totalCount
            ),
            found.currentIndex,
            found.totalCount
        )
        return true
    }

    private suspend fun resolveStory(startArticleId: Long): Boolean {
        val ids = reader.getStoryArticleIds(startArticleId)
        show(
            LoadedWindow(ids = ids, startIndex = 0, hasBefore = false, hasAfter = false),
            ids.indexOf(startArticleId).coerceAtLeast(0),
            ids.size
        )
        return true
    }

    private fun show(loaded: LoadedWindow, currentIndex: Int, totalCount: Int) {
        uiState.update {
            it.copy(
                navigation = it.navigation.resolveList(
                    currentIndex = currentIndex,
                    windowStartIndex = loaded.startIndex,
                    totalCount = totalCount.coerceAtLeast(loaded.ids.size),
                    entryCount = loaded.ids.size
                )
            )
        }
        window.value = loaded
    }

    private suspend fun extend(current: LoadedWindow, direction: ListDirection) {
        val edge = if (direction == ListDirection.AFTER) current.ids.last() else current.ids.first()
        val known = current.ids.toHashSet()
        val found = reader.getListNeighbours(query, edge, direction, WINDOW_RADIUS).filterNot(known::contains)
        window.value = when (direction) {
            ListDirection.AFTER -> {
                val ids = current.ids + found
                val dropped = (ids.size - MAX_WINDOW_SIZE).coerceAtLeast(0)
                current.copy(
                    ids = ids.drop(dropped),
                    startIndex = current.startIndex + dropped,
                    hasBefore = current.hasBefore || dropped > 0,
                    hasAfter = found.isNotEmpty()
                )
            }
            ListDirection.BEFORE -> {
                val ids = found + current.ids
                val dropped = (ids.size - MAX_WINDOW_SIZE).coerceAtLeast(0)
                current.copy(
                    ids = ids.dropLast(dropped),
                    startIndex = (current.startIndex - found.size).coerceAtLeast(0),
                    hasBefore = found.isNotEmpty(),
                    hasAfter = current.hasAfter || dropped > 0
                )
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observe(startArticleId: Long) {
        window.flatMapLatest { loaded ->
            val ids = loaded?.ids.orEmpty()
            reader.observeArticles(ids).map { articles -> loaded to articles }
        }.collect { (loaded, articles) ->
            if (loaded != null) showEntries(loaded, articles, startArticleId)
        }
    }

    private fun showEntries(loaded: LoadedWindow, articles: List<Entry>, startArticleId: Long) {
        if (uiState.value.navigation.entries.isEmpty() && articles.none { it.id == startArticleId }) {
            fail(R.string.article_no_longer_available)
            return
        }
        uiState.update { state ->
            val navigation = state.navigation
            val shownId = navigation.entries.getOrNull(navigation.currentIndex)?.id ?: startArticleId
            val entries = mergeReaderEntries(loaded.ids, articles, navigation.entries)
            val index = entries.indexOfFirst { it.id == shownId }.coerceAtLeast(0)
            state.copy(
                navigation = navigation.copy(
                    entries = entries,
                    listWindowStartIndex = loaded.startIndex,
                    listSize = navigation.listSize.coerceAtLeast(loaded.startIndex + loaded.ids.size),
                    isLoading = false,
                    error = null
                ).selectIndex(index)
            )
        }
        onEntriesChanged(uiState.value.navigation.currentIndex)
    }

    private fun fail(message: Int) {
        uiState.update {
            it.copy(navigation = it.navigation.copy(isLoading = false, error = UiText.Resource(message)))
        }
    }
}
