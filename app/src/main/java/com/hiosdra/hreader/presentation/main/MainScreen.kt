package com.hiosdra.hreader.presentation.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.sync.SyncOperationState
import com.hiosdra.hreader.presentation.navigation.Routes
import com.hiosdra.hreader.presentation.article.ArticleListGrouped
import com.hiosdra.hreader.presentation.components.ArticleListSkeleton
import com.hiosdra.hreader.presentation.feedback.FeedbackKind
import com.hiosdra.hreader.presentation.feedback.FeedbackRequest
import com.hiosdra.hreader.presentation.feedback.showFeedback
import com.hiosdra.hreader.presentation.text.resolve
import com.hiosdra.hreader.presentation.theme.Motion
import java.time.Instant

private enum class MainPhase { LOADING, FIRST_SYNC, EMPTY, ARTICLES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainScreen(
    navController: NavController,
    onOpenSubscriptions: () -> Unit,
    onLeaveFeed: () -> Unit = {},
    onFeedMarkedRead: (Long) -> Unit = {},
    feedId: Long? = null,
    viewModel: MainViewModel,
    needsLocalNetworkAccess: Boolean = false,
    onAllowLocalNetwork: () -> Unit = {},
    onShowRelatedSources: (Long) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isSearching = uiState.searchQuery.isNotBlank()
    val browsedArticles = viewModel.articles.collectAsLazyPagingItems()
    val searchResults = if (isSearching) viewModel.searchResults.collectAsLazyPagingItems() else null
    val shownSearchResults = searchResults?.takeIf { it.itemCount > 0 || it.loadState.refresh !is LoadState.Loading }
    val showsSearchResults = shownSearchResults != null
    val articles = shownSearchResults ?: browsedArticles
    val refreshState = articles.loadState.refresh

    LaunchedEffect(feedId) { viewModel.setFeed(feedId) }

    val unreadCount = if (isSearching) 0 else uiState.unreadCount
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val browsingListState = rememberSaveable(feedId, saver = LazyListState.Saver) { LazyListState() }
    val searchListState = rememberSaveable(feedId, uiState.searchQuery, saver = LazyListState.Saver) { LazyListState() }
    val listState = if (showsSearchResults) searchListState else browsingListState
    val searchActive = rememberSaveable { mutableStateOf(false) }
    val searchFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val density = LocalDensity.current
    var dockHeight by remember { mutableStateOf(80.dp) }
    var offlineBannerDismissed by rememberSaveable { mutableStateOf(false) }
    val undoActionLabel = stringResource(R.string.action_undo)
    val retryActionLabel = stringResource(R.string.action_retry)
    val offlineStartedMessage = stringResource(R.string.offline_downloading)
    val emptyState = when {
        refreshState is LoadState.Error && articles.itemCount == 0 -> EmptyStateModel(
            error = stringResource(R.string.main_could_not_read_stored_articles),
            onRetry = articles::retry
        )
        articles.itemCount == 0 && uiState.syncState == SyncOperationState.FAILED -> EmptyStateModel(
            error = stringResource(R.string.error_refresh_articles),
            onRetry = viewModel::refreshFromNetwork
        )
        else -> EmptyStateModel(
            isSyncing = uiState.syncState == SyncOperationState.RUNNING,
            onRetry = viewModel::refreshFromNetwork
        )
    }

    BackHandler(enabled = searchActive.value) {
        searchActive.value = false
        viewModel.updateSearchQuery("")
        keyboardController?.hide()
    }

    LaunchedEffect(searchActive.value) {
        if (searchActive.value) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(uiState.searchQuery) {
        if (uiState.searchQuery.isNotBlank()) searchActive.value = true
    }

    LaunchedEffect(uiState.isOnline) {
        if (uiState.isOnline) offlineBannerDismissed = false
    }

    uiState.undo?.let { undo ->
        val undoMessage = undo.message.resolve()
        LaunchedEffect(undo.id) {
            try {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showFeedback(
                    FeedbackRequest(
                        message = undoMessage,
                        kind = FeedbackKind.UNDO,
                        supportingText = undo.feedTitle,
                        actionLabel = undoActionLabel,
                        onAction = viewModel::undoLastAction
                    )
                )
            } finally {
                viewModel.dismissUndo(undo.id)
            }
        }
    }

    uiState.error?.let { message ->
        val errorMessage = message.resolve()
        LaunchedEffect(message) {
            if (articles.itemCount == 0) return@LaunchedEffect
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showFeedback(
                FeedbackRequest(
                    message = errorMessage,
                    kind = FeedbackKind.RECOVERABLE_ERROR,
                    actionLabel = retryActionLabel,
                    onAction = viewModel::refreshFromNetwork
                )
            )
            viewModel.dismissError()
        }
    }

    uiState.notice?.let { notice ->
        val noticeMessage = notice.resolve()
        LaunchedEffect(notice) {
            try {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showFeedback(FeedbackRequest(message = noticeMessage))
            } finally {
                viewModel.dismissNotice()
            }
        }
    }

    uiState.bulkReadFailure?.let { failure ->
        val message = stringResource(R.string.main_bulk_read_failed)
        LaunchedEffect(failure.id) {
            try {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showFeedback(
                    FeedbackRequest(
                        message = message,
                        supportingText = failure.feedTitle,
                        kind = FeedbackKind.RECOVERABLE_ERROR,
                        actionLabel = retryActionLabel,
                        onAction = { viewModel.retryBulkRead(failure, onFeedMarkedRead) }
                    )
                )
            } finally {
                viewModel.dismissBulkReadFailure(failure.id)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            snackbarHost = {},
            topBar = {
                MainTopBar(
                    MainTopBarBindings(
                        uiState = uiState,
                        unreadCount = unreadCount,
                        feedId = feedId,
                        scrollBehavior = scrollBehavior,
                        searchActive = searchActive,
                        searchFocusRequester = searchFocusRequester,
                        keyboardController = keyboardController,
                        offlineBannerDismissed = offlineBannerDismissed,
                        onDismissOfflineBanner = { offlineBannerDismissed = true },
                        onOpenSubscriptions = onOpenSubscriptions,
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenCuration = { navController.navigate(Routes.CURATION) },
                        onDismissAiModelWarning = viewModel::dismissAiModelWarning,
                        onRefresh = viewModel::refreshFromNetwork,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onShowReadArticles = viewModel::setShowReadArticles,
                        onPrepareOffline = viewModel::prepareForOffline,
                        onLeaveFeed = onLeaveFeed,
                        snackbarHostState = snackbarHostState,
                        snackbarScope = snackbarScope,
                        offlineStartedMessage = offlineStartedMessage,
                        needsLocalNetworkAccess = needsLocalNetworkAccess,
                        onAllowLocalNetwork = onAllowLocalNetwork
                    )
                )
            }
        ) { paddingValues ->
            val phase = when {
                articles.itemCount > 0 -> MainPhase.ARTICLES
                refreshState is LoadState.Loading -> MainPhase.LOADING
                !uiState.hasCompletedSync &&
                    uiState.readCount == 0 &&
                    uiState.syncState == SyncOperationState.RUNNING -> MainPhase.FIRST_SYNC
                else -> MainPhase.EMPTY
            }
            AnimatedContent(
                targetState = phase,
                transitionSpec = { Motion.contentFade() },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                label = "article list phase"
            ) { shownPhase ->
                when (shownPhase) {
                    MainPhase.LOADING -> ArticleListSkeleton()
                    MainPhase.FIRST_SYNC -> InitialSyncState(modifier = Modifier)
                    MainPhase.EMPTY -> EmptyState(
                        modifier = Modifier,
                        model = emptyState,
                        hasSearchQuery = uiState.searchQuery.isNotBlank(),
                        showReadArticles = uiState.showReadArticles,
                        readCount = uiState.readCount,
                        feedId = feedId,
                        onClearSearch = { viewModel.updateSearchQuery("") },
                        onBrowseFeeds = onOpenSubscriptions,
                        onAddFeed = { navController.navigate(Routes.addFeed()) },
                        onBack = onLeaveFeed,
                        onShowAllArticles = {
                            viewModel.setShowReadArticles(true)
                            viewModel.updateSearchQuery("")
                        }
                    )
                    MainPhase.ARTICLES -> PullToRefreshBox(
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = viewModel::refreshFromNetwork,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val onOpenArticle = remember(viewModel, feedId, showsSearchResults, navController) {
                            { articleId: Long ->
                                val query = viewModel.currentQuery()
                                    .withFeed(feedId, Instant.now())
                                    .let { if (showsSearchResults) it else it.withSearch("") }
                                navController.navigate(
                                    Routes.article(
                                        feedId = query.feedId,
                                        startArticleId = articleId,
                                        includeRead = query.includeRead,
                                        sessionStartMillis = query.sessionStart.toEpochMilli(),
                                        searchQuery = query.searchQuery
                                    )
                                )
                            }
                        }
                        ArticleListGrouped(
                            items = articles,
                            modifier = Modifier.fillMaxSize(),
                            listState = listState,
                            onOpen = onOpenArticle,
                            onCheckedChange = viewModel::updateEntryReadStatus,
                            onShowRelatedSources = onShowRelatedSources,
                            readStateAnimationEnabled = !uiState.isBulkReadStateUpdating &&
                                uiState.syncState != com.hiosdra.hreader.core.application.sync.SyncOperationState.RUNNING,
                            showFeed = feedId == null,
                            contentPadding = PaddingValues(bottom = dockHeight + 32.dp),
                            onImpressions = viewModel::recordImpressions,
                        )
                    }
                }
            }
        }
        MainActionDock(
            unreadCount = unreadCount,
            busy = uiState.isBulkReadStateUpdating || viewModel.currentQuery().feedId != feedId,
            snackbarHostState = snackbarHostState,
            onMarkRead = { viewModel.markAllAsRead(onFeedMarkedRead) },
            modifier = Modifier.align(Alignment.BottomCenter),
            onHeightChanged = { dockHeight = with(density) { it.toDp() } }
        )
    }
}
