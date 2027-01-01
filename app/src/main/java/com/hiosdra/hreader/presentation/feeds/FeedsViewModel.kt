package com.hiosdra.hreader.presentation.feeds

import com.hiosdra.hreader.core.domain.model.FeedContentAssessment
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.domain.model.Feed
import com.hiosdra.hreader.core.application.usecase.feeds.FeedUseCase
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import com.hiosdra.hreader.presentation.text.UiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

data class FeedsUiState(
    val smartFeaturesEnabled: Boolean = true,
    val feeds: List<Feed> = emptyList(),
    val filteredFeeds: List<Feed> = emptyList(),
    val searchQuery: String = "",
    val unreadCounts: Map<Long, Int> = emptyMap(),
    val isLoading: Boolean = false,
    val error: UiText? = null,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
    val messageCanRetry: Boolean = false,
    val isBusy: Boolean = false,
    val isOnline: Boolean = true,
    val isDemo: Boolean = false,
    val contentAssessments: Map<Long, FeedContentAssessment> = emptyMap()
)

class FeedsViewModel(
    private val feeds: FeedUseCase,
    private val syncActivity: Flow<Boolean>
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        FeedsUiState(
            isDemo = feeds.isDemo,
            isOnline = feeds.isOnline.value,
            smartFeaturesEnabled = feeds.smartFeaturesEnabled()
        )
    )
    val uiState: StateFlow<FeedsUiState> = _uiState.asStateFlow()

    private var rowOrder: Map<Long, Int> = emptyMap()
    private var retryAction: (() -> Unit)? = null
    private var syncBaselineUnreadCounts: Map<Long, Int>? = null
    private var syncBaselineRowOrder: Map<Long, Int> = emptyMap()
    private var latestUnreadCounts = emptyMap<Long, Int>()
    private var hasObservedUnreadCounts = false
    private var syncBaselinePending = false
    private var isSyncActive = false
    private var isDrawerVisible = false
    private var hasRefreshedFromNetwork = false

    init {
        observeSyncActivity()
        observeUnreadCounts()
        loadFeeds(refreshFromNetwork = false)
        viewModelScope.launch {
            feeds.isOnline.drop(1).collect { online ->
                _uiState.value = _uiState.value.copy(isOnline = online)
                if (online && (isDrawerVisible || _uiState.value.feeds.isEmpty())) {
                    loadFeeds(refreshFromNetwork = true)
                }
            }
        }
    }

    private fun observeUnreadCounts() {
        viewModelScope.launch {
            feeds.observeUnreadCounts().collect { unreadCounts ->
                updateFeedOrder(unreadCounts, rememberCounts = true)
            }
        }
    }

    private fun observeSyncActivity() {
        viewModelScope.launch {
            syncActivity.collect { isActive ->
                val startsSync = isActive && !isSyncActive
                isSyncActive = isActive
                if (startsSync) {
                    syncBaselineRowOrder = currentRowOrder()
                    if (hasObservedUnreadCounts) {
                        syncBaselineUnreadCounts = latestUnreadCounts
                        syncBaselinePending = false
                    } else {
                        syncBaselineUnreadCounts = null
                        syncBaselinePending = true
                    }
                }
                if (hasObservedUnreadCounts) {
                    updateFeedOrder(_uiState.value.unreadCounts, rememberCounts = false)
                }
            }
        }
    }

    private fun rememberUnreadCounts(unreadCounts: Map<Long, Int>) {
        if (syncBaselinePending) {
            syncBaselineUnreadCounts = unreadCounts
            if (syncBaselineRowOrder.isEmpty()) {
                syncBaselineRowOrder = currentRowOrder()
            }
            syncBaselinePending = false
        }
        latestUnreadCounts = unreadCounts
        hasObservedUnreadCounts = true
    }

    private fun currentRowOrder(): Map<Long, Int> {
        val currentFeeds = _uiState.value.feeds
        return if (currentFeeds.isNotEmpty()) {
            currentFeeds.withIndex().associate { (position, feed) -> feed.id to position }
        } else {
            rowOrder
        }
    }

    private fun updateFeedOrder(unreadCounts: Map<Long, Int>, rememberCounts: Boolean) {
        val current = _uiState.value
        val ordered = placeRows(current.feeds, unreadCounts, rememberCounts)
        _uiState.value = current.copy(
            feeds = ordered,
            filteredFeeds = ordered,
            unreadCounts = unreadCounts
        )
        if (current.searchQuery.isNotEmpty()) {
            filterFeeds()
        }
    }

    fun setDrawerVisible(visible: Boolean) {
        if (isDrawerVisible == visible) return

        if (visible) {
            if (syncBaselineUnreadCounts != null && syncBaselineRowOrder.isNotEmpty()) {
                rowOrder = syncBaselineRowOrder
            }
            isDrawerVisible = true
            if (!hasRefreshedFromNetwork && (feeds.isOnline.value || feeds.isDemo)) {
                refreshFeedsOnly()
            }
        } else {
            isDrawerVisible = false
            if (!isSyncActive) {
                syncBaselineUnreadCounts = null
                syncBaselineRowOrder = emptyMap()
                syncBaselinePending = false
            }
        }

        updateFeedOrder(_uiState.value.unreadCounts, rememberCounts = false)
    }

    fun reload() {
        loadFeeds(refreshFromNetwork = true)
    }

    fun updateSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        filterFeeds()
    }

    private fun filterFeeds() {
        val query = _uiState.value.searchQuery.lowercase().trim()
        val filteredFeeds = if (query.isEmpty()) {
            _uiState.value.feeds
        } else {
            _uiState.value.feeds.filter { feed ->
                feed.title.lowercase().contains(query) ||
                feed.siteUrl?.lowercase()?.contains(query) == true
            }
        }
        _uiState.value = _uiState.value.copy(filteredFeeds = filteredFeeds)
    }

    private fun refreshFeedsOnly() {
        if (_uiState.value.isLoading) return
        if (_uiState.value.feeds.isEmpty()) {
            loadFeeds(refreshFromNetwork = true)
            return
        }
        _uiState.value = _uiState.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            val refreshed = runCatchingCancellable { feeds.refreshFeeds() }
            refreshed.fold(
                onSuccess = { freshFeeds ->
                    hasRefreshedFromNetwork = true
                    publish(freshFeeds, _uiState.value.unreadCounts, rememberCounts = false)
                },
                onFailure = { failure ->
                    Log.w("FeedsViewModel", "Falling back to the cached subscriptions", failure)
                    _uiState.value = _uiState.value.copy(isLoading = false)
                }
            )
        }
    }

    private fun loadFeeds(refreshFromNetwork: Boolean = true) {
        if (_uiState.value.isLoading) return

        _uiState.value = _uiState.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            val cachedFeeds = runCatchingCancellable { feeds.getCachedFeeds() }.getOrDefault(emptyList())
            val cachedCounts = runCatchingCancellable { feeds.getCachedUnreadCounts() }.getOrDefault(emptyMap())
            if (cachedFeeds.isNotEmpty()) {
                publish(cachedFeeds, cachedCounts)
            }

            val shouldRefresh = refreshFromNetwork || cachedFeeds.isEmpty()
            if ((!feeds.isOnline.value && !feeds.isDemo) || !shouldRefresh) {
                _uiState.value = _uiState.value.copy(isLoading = false)
                return@launch
            }

            val refreshed = runCatchingCancellable { feeds.refreshFeeds() }
            refreshed.fold(
                onSuccess = { freshFeeds ->
                    hasRefreshedFromNetwork = true
                    publish(freshFeeds, _uiState.value.unreadCounts)
                },
                onFailure = { failure ->
                    Log.w("FeedsViewModel", "Falling back to the cached subscriptions", failure)
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = UiText.Resource(R.string.feeds_load_error).takeIf { cachedFeeds.isEmpty() }
                    )
                }
            )
        }
    }

    fun deleteFeed(feedId: Long) {
        val title = _uiState.value.feeds.find { it.id == feedId }?.title
        runFeedAction(
            success = {
                if (title == null) {
                    UiText.Resource(R.string.feeds_unsubscribed_generic)
                } else {
                    UiText.Resource(R.string.feeds_unsubscribed, listOf(title))
                }
            },
            failure = { _ -> UiText.Resource(R.string.feeds_unsubscribe_error) },
            retry = { deleteFeed(feedId) }
        ) { feeds.deleteFeed(feedId) }
    }

    fun renameFeed(feedId: Long, title: String) {
        val trimmed = title.trim()
        if (trimmed.isBlank()) return
        runFeedAction(
            failure = { _ -> UiText.Resource(R.string.feeds_rename_error) },
            retry = { renameFeed(feedId, trimmed) }
        ) { feeds.renameFeed(feedId, trimmed) }
    }

    fun setAiOverviewPreloading(feedId: Long, enabled: Boolean) {
        updateFeedSetting(
            feedId = feedId,
            value = enabled,
            current = Feed::preloadAiOverview,
            update = { feed, value -> feed.copy(preloadAiOverview = value) },
            action = { feeds.setAiOverviewPreloading(feedId, enabled) },
            errorRes = R.string.feeds_preload_ai_overview_error,
            retry = { setAiOverviewPreloading(feedId, enabled) }
        )
    }

    fun setAiArticleSummaryPreloading(feedId: Long, enabled: Boolean) {
        updateFeedSetting(
            feedId = feedId,
            value = enabled,
            current = Feed::preloadAiArticleSummary,
            update = { feed, value -> feed.copy(preloadAiArticleSummary = value) },
            action = { feeds.setAiArticleSummaryPreloading(feedId, enabled) },
            errorRes = R.string.feeds_preload_ai_article_summary_error,
            retry = { setAiArticleSummaryPreloading(feedId, enabled) }
        )
    }

    fun setAutoMarkRead(feedId: Long, enabled: Boolean) {
        updateFeedSetting(
            feedId = feedId,
            value = enabled,
            current = Feed::autoMarkRead,
            update = { feed, value -> feed.copy(autoMarkRead = value) },
            action = { feeds.setAutoMarkRead(feedId, enabled) },
            errorRes = R.string.feeds_auto_mark_read_error,
            retry = { setAutoMarkRead(feedId, enabled) }
        )
    }

    fun setContentMode(feedId: Long, mode: FeedContentMode) {
        updateFeedSetting(
            feedId = feedId,
            value = mode,
            current = Feed::contentMode,
            update = { feed, value -> feed.copy(contentMode = value) },
            action = { feeds.setContentMode(feedId, mode) },
            errorRes = R.string.feeds_content_error,
            retry = { setContentMode(feedId, mode) }
        )
    }

    fun assessContent(feedId: Long) {
        viewModelScope.launch {
            val assessment = runCatchingCancellable { feeds.assessContent(feedId) }.getOrNull() ?: return@launch
            _uiState.value = _uiState.value.copy(
                contentAssessments = _uiState.value.contentAssessments + (feedId to assessment)
            )
        }
    }

    fun importOpml(xml: String) {
        runFeedAction(
            success = {
                UiText.Resource(
                    R.string.feeds_imported,
                    listOf(
                        UiText.Plural(R.plurals.feeds_imported_added, it.added, listOf(it.added)),
                        UiText.Plural(
                            R.plurals.feeds_imported_subscribed,
                            it.skipped,
                            listOf(it.skipped)
                        ),
                        UiText.Plural(
                            R.plurals.feeds_imported_failed,
                            it.failed.size,
                            listOf(it.failed.size)
                        )
                    )
                )
            },
            failure = { _ -> UiText.Resource(R.string.feeds_import_error) }
        ) { feeds.importOpml(xml) }
    }

    suspend fun exportOpmlTo(title: String, write: suspend (String) -> Boolean) {
        retryAction = null
        val opml = runCatchingCancellable { feeds.exportOpml(title) }
            .onFailure { Log.w("FeedsViewModel", "OPML export failed", it) }
            .getOrNull()
        val written = opml != null && write(opml)
        _uiState.value = _uiState.value.copy(
            message = UiText.Resource(if (written) R.string.feeds_exported else R.string.feeds_file_write_failed),
            messageIsError = !written,
            messageCanRetry = false
        )
    }

    fun reportUnreadableFile() {
        retryAction = null
        _uiState.value = _uiState.value.copy(
            message = UiText.Resource(R.string.feeds_file_read_failed),
            messageIsError = true,
            messageCanRetry = false
        )
    }

    fun dismissMessage() {
        retryAction = null
        _uiState.value = _uiState.value.copy(
            message = null,
            messageIsError = false,
            messageCanRetry = false
        )
    }

    fun retryLastAction() {
        val retry = retryAction ?: return
        retryAction = null
        _uiState.value = _uiState.value.copy(
            message = null,
            messageIsError = false,
            messageCanRetry = false
        )
        retry()
    }

    fun nextFeedId(currentFeedId: Long): Long? {
        val state = _uiState.value
        val visibleFeeds = state.filteredFeeds
        return if (visibleFeeds.any { it.id == currentFeedId }) {
            nextSubscriptionId(visibleFeeds, currentFeedId)
        } else {
            nextSubscriptionId(state.feeds, currentFeedId)
        }
    }

    private fun <T> runFeedAction(
        success: ((T) -> UiText)? = null,
        failure: (Throwable) -> UiText,
        retry: (() -> Unit)? = null,
        action: suspend () -> T
    ) {
        if (!feeds.isOnline.value && !feeds.isDemo) {
            retryAction = null
            _uiState.value = _uiState.value.copy(
                message = UiText.Resource(R.string.feeds_need_connection),
                messageIsError = true,
                messageCanRetry = false
            )
            return
        }
        viewModelScope.launch {
            retryAction = null
            _uiState.value = _uiState.value.copy(
                isBusy = true,
                message = null,
                messageIsError = false,
                messageCanRetry = false
            )
            val result = runCatchingCancellable { action() }
            val failed = result.isFailure
            retryAction = retry.takeIf { failed }
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                message = feedActionUiText(result, success, failure),
                messageIsError = failed,
                messageCanRetry = failed && retry != null
            )
            if (result.isSuccess) loadFeeds()
        }
    }

    private fun placeRows(
        feeds: List<Feed>,
        unreadCounts: Map<Long, Int>,
        rememberCounts: Boolean = true
    ): List<Feed> {
        if (rememberCounts) rememberUnreadCounts(unreadCounts)
        val placed = if (isDrawerVisible && syncBaselineUnreadCounts != null) {
            holdRowOrder(feeds, unreadCounts, rowOrder, syncBaselineUnreadCounts)
        } else {
            sortSubscriptions(feeds, unreadCounts)
        }
        rowOrder = placed.withIndex().associate { (position, feed) -> feed.id to position }
        if (syncBaselineUnreadCounts != null && syncBaselineRowOrder.isEmpty()) {
            syncBaselineRowOrder = rowOrder
        }
        return placed
    }

    private fun publish(
        feeds: List<Feed>,
        unreadCounts: Map<Long, Int>,
        rememberCounts: Boolean = true
    ) {
        val ordered = placeRows(feeds, unreadCounts, rememberCounts)
        _uiState.value = _uiState.value.copy(
            feeds = ordered,
            filteredFeeds = ordered,
            unreadCounts = unreadCounts,
            isLoading = false,
            error = null
        )
        if (_uiState.value.searchQuery.isNotEmpty()) {
            filterFeeds()
        }
    }

    private fun <T> updateFeedSetting(
        feedId: Long,
        value: T,
        current: (Feed) -> T,
        update: (Feed, T) -> Feed,
        action: suspend () -> Unit,
        errorRes: Int,
        retry: () -> Unit
    ) {
        if (_uiState.value.isBusy) return
        val feed = _uiState.value.feeds.firstOrNull { it.id == feedId } ?: return
        val previous = current(feed)
        if (previous == value) return

        updateFeed(feedId) { update(it, value) }
        retryAction = null
        _uiState.value = _uiState.value.copy(isBusy = true, message = null)
        viewModelScope.launch {
            val result = runCatchingCancellable { action() }
            val failed = result.isFailure
            if (failed) updateFeed(feedId) { update(it, previous) }
            retryAction = retry.takeIf { failed }
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                message = UiText.Resource(errorRes).takeIf { failed },
                messageIsError = failed,
                messageCanRetry = failed
            )
        }
    }

    private fun updateFeed(feedId: Long, transform: (Feed) -> Feed) {
        _uiState.value = _uiState.value.copy(
            feeds = _uiState.value.feeds.map { feed ->
                if (feed.id == feedId) transform(feed) else feed
            },
            filteredFeeds = _uiState.value.filteredFeeds.map { feed ->
                if (feed.id == feedId) transform(feed) else feed
            }
        )
    }
}

internal fun <T> feedActionMessage(
    result: Result<T>,
    success: ((T) -> String)?,
    failure: (Throwable) -> String
): String? = result.fold(
    onSuccess = { success?.invoke(it) },
    onFailure = failure
)

private fun <T> feedActionUiText(
    result: Result<T>,
    success: ((T) -> UiText)?,
    failure: (Throwable) -> UiText
): UiText? = result.fold(
    onSuccess = { success?.invoke(it) },
    onFailure = failure
)

internal fun sortSubscriptions(feeds: List<Feed>, unreadCounts: Map<Long, Int>): List<Feed> =
    feeds.sortedWith(
        compareByDescending<Feed> { unreadCounts[it.id] ?: 0 }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
    )

internal fun holdRowOrder(
    feeds: List<Feed>,
    unreadCounts: Map<Long, Int>,
    rowOrder: Map<Long, Int>,
    syncBaselineUnreadCounts: Map<Long, Int>? = null
): List<Feed> = orderSubscriptionsBySyncGroup(
    feeds = feeds,
    unreadCounts = unreadCounts,
    syncBaselineUnreadCounts = syncBaselineUnreadCounts,
    rowOrder = rowOrder
)

internal fun orderSubscriptionsBySyncGroup(
    feeds: List<Feed>,
    unreadCounts: Map<Long, Int>,
    syncBaselineUnreadCounts: Map<Long, Int>?,
    rowOrder: Map<Long, Int>
): List<Feed> = feeds.sortedWith(
    compareBy<Feed> {
        val currentCount = unreadCounts[it.id] ?: 0
        when {
            currentCount <= 0 -> 2
            syncBaselineUnreadCounts == null || (syncBaselineUnreadCounts[it.id] ?: 0) > 0 -> 0
            else -> 1
        }
    }
        .thenBy { rowOrder[it.id] ?: Int.MAX_VALUE }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
)

internal fun nextSubscriptionId(feeds: List<Feed>, currentFeedId: Long): Long? {
    val currentIndex = feeds.indexOfFirst { it.id == currentFeedId }
    if (currentIndex == -1) return null
    return feeds.getOrNull(currentIndex + 1)?.id
}
