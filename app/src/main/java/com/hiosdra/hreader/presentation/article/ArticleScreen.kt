package com.hiosdra.hreader.presentation.article

import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import java.time.Instant
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import coil3.ImageLoader as CoilImageLoader
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.content.hasReadableArticleText
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.port.out.ArticleImageDownloader
import com.hiosdra.hreader.core.application.port.out.ArticleImageLoader
import com.hiosdra.hreader.core.application.port.out.ArticleImageSharer
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlayer
import com.hiosdra.hreader.core.application.port.out.PaywallBypass
import com.hiosdra.hreader.core.application.port.out.RemoteResourcePolicy
import com.hiosdra.hreader.core.application.paywall.PaywallBypassMethod
import com.hiosdra.hreader.core.application.port.out.TtsModelGateway
import com.hiosdra.hreader.core.application.tts.TtsModel
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.core.domain.model.isRead
import com.hiosdra.hreader.presentation.components.rememberNotificationPermissionRequest
import com.hiosdra.hreader.presentation.feedback.FeedbackKind
import com.hiosdra.hreader.presentation.feedback.FeedbackRequest
import com.hiosdra.hreader.presentation.feedback.showFeedback
import com.hiosdra.hreader.presentation.navigation.ArticleRouteArguments
import com.hiosdra.hreader.presentation.navigation.Routes
import com.hiosdra.hreader.presentation.story.RelatedSourcesSheet
import com.hiosdra.hreader.presentation.story.RelatedSourcesViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

internal const val MIN_ARTICLE_TEXT_SCALE = 0.85f
internal const val MAX_ARTICLE_TEXT_SCALE = 1.35f
internal const val FEED_PAGER_SNAP_POSITIONAL_THRESHOLD = 0.72f
internal const val WEB_PAGER_SNAP_POSITIONAL_THRESHOLD = 0.85f
internal const val READING_POSITION_SAMPLE_MILLIS = 400L

internal const val MAX_SAFE_ARTICLE_WEB_VIEW_HEIGHT_PX = 262_000

internal fun safeArticleWebViewHeightPx(contentHeightPx: Int): Int =
    contentHeightPx.coerceIn(0, MAX_SAFE_ARTICLE_WEB_VIEW_HEIGHT_PX)

internal fun articleWebViewNeedsInternalScroll(contentHeightPx: Int): Boolean =
    contentHeightPx > MAX_SAFE_ARTICLE_WEB_VIEW_HEIGHT_PX

internal fun articleWebViewRestoreScrollY(
    progress: Float,
    contentHeightPx: Int,
    viewportHeightPx: Int
): Int {
    val maxScrollY = readerWebViewMaxScrollPx(contentHeightPx, viewportHeightPx)
    return (progress.coerceIn(0f, 1f) * maxScrollY).roundToInt()
}

internal fun initialArticlePagerPage(currentIndex: Int, entryCount: Int): Int? =
    currentIndex.takeIf { it in 0 until entryCount }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ArticleScreen(
    navController: NavHostController,
    routeArguments: ArticleRouteArguments,
    paywallBypassService: PaywallBypass,
    ttsModelManager: TtsModelGateway,
    ttsController: ArticleTtsPlayer,
    articleImageLoader: ArticleImageLoader,
    coilImageLoader: CoilImageLoader,
    remoteResourcePolicy: RemoteResourcePolicy,
    articleImageSharer: ArticleImageSharer,
    articleImageDownloader: ArticleImageDownloader,
    viewModel: ArticleViewModel,
    relatedSourcesViewModel: RelatedSourcesViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigation = uiState.navigation
    val content = uiState.content
    val ai = uiState.ai
    val displayPreferences by viewModel.displayPreferences.collectAsStateWithLifecycle()
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    val pagerState = rememberPagerState(initialPage = 0) { navigation.entries.size }
    val effectChannel = remember { Channel<ArticleRouteEffect>(Channel.BUFFERED) }
    val effects = remember(effectChannel) { effectChannel.receiveAsFlow() }
    val dispatchEffect: (ArticleRouteEffect) -> Unit = remember(effectChannel) {
        { effect -> effectChannel.trySend(effect) }
    }
    var isWebViewMode by rememberSaveable { mutableStateOf(false) }
    val textScale = displayPreferences.textScale
    var textSizeSheetVisible by rememberSaveable { mutableStateOf(false) }
    var pagerPositioned by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val feedbackScope = rememberCoroutineScope()
    val onFeedback: (FeedbackRequest) -> Unit = { request ->
        feedbackScope.launch { snackbarHostState.showFeedback(request) }
    }
    fun reloadArticleList() {
        viewModel.openList(
            ArticleListSource(
                query = ArticleListQuery(
                    feedId = routeArguments.feedId,
                    includeRead = routeArguments.includeRead,
                    searchQuery = routeArguments.searchQuery,
                    sessionStart = Instant.ofEpochMilli(routeArguments.sessionStartMillis)
                ),
                startArticleId = routeArguments.startArticleId,
                storyOnly = routeArguments.storyOnly,
            )
        )
    }
    ArticleRouteEffectHost(
        effects = effects,
        context = navController.context,
        paywallBypassService = paywallBypassService,
        articleImageSharer = articleImageSharer,
        articleImageDownloader = articleImageDownloader,
        onFeedback = onFeedback
    )

    val ttsState by ttsController.state.collectAsStateWithLifecycle()
    val ttsModelStatuses by ttsModelManager.statuses.collectAsStateWithLifecycle()
    val configuredTtsModel = displayPreferences.ttsModel
    val configuredPaywallBypassMethod = displayPreferences.defaultPaywallBypassMethod
    var temporaryTtsModel by remember { mutableStateOf<TtsModel?>(null) }
    var ttsPlayerSheetVisible by rememberSaveable { mutableStateOf(false) }
    var paywallMethodPickerVisible by rememberSaveable { mutableStateOf(false) }
    var ttsMiniPlayerHeightPx by remember { mutableIntStateOf(0) }
    val ttsStartAnchors = remember { ArticleTtsStartAnchors() }
    val ttsScope = rememberCoroutineScope()
    val requestNotificationPermission = rememberNotificationPermissionRequest()

    LaunchedEffect(routeArguments) {
        reloadArticleList()
    }
    LaunchedEffect(currentRoute) {
        viewModel.refreshDisplayPreferences()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onReaderResumed()
                Lifecycle.Event.ON_STOP -> viewModel.onReaderPaused()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val currentOfflinePageAvailable = navigation.entries
        .getOrNull(navigation.currentIndex)
        ?.id
        ?.let(content.offlinePages::containsKey) == true
    LaunchedEffect(content.isOnline, navigation.currentIndex, currentOfflinePageAvailable) {
        if (!content.isOnline && !currentOfflinePageAvailable) {
            isWebViewMode = false
        }
    }

    LaunchedEffect(navigation.entries.size, navigation.currentIndex) {
        val initialPage = initialArticlePagerPage(
            currentIndex = navigation.currentIndex,
            entryCount = navigation.entries.size
        )
        if (pagerPositioned || initialPage == null) return@LaunchedEffect
        pagerState.scrollToPage(initialPage)
        pagerPositioned = true
    }

    LaunchedEffect(pagerPositioned) {
        if (!pagerPositioned) return@LaunchedEffect
        var shownArticleId: Long? = null
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val entry = viewModel.uiState.value.navigation.entries.getOrNull(page) ?: return@collect
            if (entry.id == shownArticleId) return@collect
            shownArticleId = entry.id
            viewModel.onArticleShown(page)
            if (ttsController.state.value.articleId?.let { it != entry.id } == true) {
                ttsController.pause()
            }
            if (shouldAutomaticallyMarkRead(entry)) {
                viewModel.updateReadStatus(page, true)
            }
        }
    }

    LaunchedEffect(pagerState.settledPage, pagerPositioned) {
        if (!pagerPositioned) return@LaunchedEffect
        if (pagerState.settledPage != navigation.currentIndex && pagerState.settledPage in navigation.entries.indices) {
            viewModel.setCurrentIndex(pagerState.settledPage)
        }
    }

    val currentEntry = navigation.entries.getOrNull(navigation.currentIndex)
    val currentOfflinePage = currentEntry?.let { content.offlinePages[it.id] }
    val currentWebViewAvailable = currentEntry?.url.isExternalArticleUrl() && (content.isOnline || currentOfflinePage != null)
    val currentWebViewActive = isWebViewMode && currentWebViewAvailable
    val currentDisplayedProvenance = currentEntry?.let { entry ->
        uiState.displayedProvenance(entry, currentWebViewActive)
    }
    val ttsContent = currentEntry?.let { viewModel.getContentForEntry(it.id) }
    val contentLoadFinished = currentEntry?.let { entry ->
        viewModel.getContentStateForEntry(entry.id) != ArticleContentLoadState.LOADING
    } == true
    val ttsContentState = currentEntry?.let {
        rememberTtsContentState(ttsContent, contentLoadFinished)
    }
    val ttsPlayerContentState = ttsState.articleId?.let { articleId ->
        if (articleId == currentEntry?.id) {
            ttsContentState
        } else {
            rememberTtsContentState(
                viewModel.getContentForEntry(articleId),
                viewModel.getContentStateForEntry(articleId) != ArticleContentLoadState.LOADING
            )
        }
    }
    LaunchedEffect(ttsState.articleId) {
        if (ttsState.articleId == null) {
            ttsPlayerSheetVisible = false
            ttsMiniPlayerHeightPx = 0
        }
    }
    val ttsMiniPlayerHeight = with(LocalDensity.current) { ttsMiniPlayerHeightPx.toDp() }
    val articleBottomContentPadding = if (ttsState.articleId != null) {
        ttsMiniPlayerHeight + 16.dp
    } else {
        0.dp
    }
    val startArticleTts: (Entry, suspend () -> String?) -> Unit = { entry, startAnchor ->
        requestNotificationPermission permission@{
            val html = viewModel.getContentForEntry(entry.id) ?: return@permission
            ttsScope.launch {
                if (!withContext(Dispatchers.Default) { hasReadableArticleText(html) }) return@launch
                viewModel.recordInteraction(entry.id, ArticleInteraction.LISTENED_ALOUD)
                ttsController.play(
                    articleId = entry.id,
                    title = entry.title,
                    html = html,
                    modelOverride = temporaryTtsModel,
                    startAnchorText = startAnchor()
                )
            }
        }
    }
    val playArticleTts: (Entry) -> Unit = { entry ->
        startArticleTts(entry) { ttsStartAnchors.anchorFor(entry.id) }
    }
    val readArticleAloudFromParagraph: (Entry, String) -> Unit = { entry, paragraphText ->
        startArticleTts(entry) { paragraphText }
    }
    val retryTts = {
        ttsState.articleId
            ?.let { articleId -> navigation.entries.firstOrNull { it.id == articleId } }
            ?.let { entry ->
                if (ttsPlayerContentState == ArticleTtsContentState.AVAILABLE) {
                    playArticleTts(entry)
                } else {
                    viewModel.retryContent(entry.id)
                }
            }
        Unit
    }
    val recordCurrentArticleInteraction: (String, ArticleInteraction) -> Unit = { url, interaction ->
        currentEntry?.takeIf { it.url == url }?.let { viewModel.recordInteraction(it.id, interaction) }
    }
    val openArticleInChrome: (String) -> Unit = { url ->
        if (content.isOnline && url.isExternalArticleUrl()) {
            recordCurrentArticleInteraction(url, ArticleInteraction.OPENED_IN_BROWSER)
            dispatchEffect(ArticleRouteEffect.OpenBrowser(url))
        }
    }
    val openArticleThroughPaywall: (String, PaywallBypassMethod) -> Unit = { url, method ->
        if (content.isOnline && url.isExternalArticleUrl()) {
            recordCurrentArticleInteraction(url, ArticleInteraction.OPENED_THROUGH_PAYWALL_BYPASS)
            dispatchEffect(ArticleRouteEffect.OpenPaywall(url, method))
        }
    }
    val canUsePaywallBypass = currentEntry?.url?.let { url ->
        url.isExternalArticleUrl() && !paywallBypassService.isPaywallBypassUrl(url)
    } == true
    val markUnreadAsReadUpToLabel = if (currentEntry != null && navigation.listSize > 0 && routeArguments.followsChronology) {
        stringResource(
            if (routeArguments.feedId == null) {
                R.string.article_mark_all_feeds_read_up_to_here
            } else {
                R.string.article_mark_feed_read_up_to_here
            }
        )
    } else {
        null
    }
    val undoLabel = stringResource(R.string.action_undo)
    val context = navController.context

    val topBarState = ArticleScreenTopBarState(
        entryUrl = currentEntry?.url,
        feedTitle = currentEntry?.feed?.title,
        listPosition = navigation.currentListPosition,
        listSize = navigation.listSize,
        isWebViewMode = currentWebViewActive,
        canUseWebView = currentWebViewAvailable,
        isRead = currentEntry?.isRead == true,
        ttsContentState = ttsContentState,
        isTtsActive = ttsState.articleId != null,
        isOnline = content.isOnline,
        defaultPaywallBypassMethod = configuredPaywallBypassMethod,
        canUsePaywallBypass = canUsePaywallBypass,
        displayedProvenance = currentDisplayedProvenance,
        markUnreadAsReadUpToLabel = markUnreadAsReadUpToLabel,
        relatedSourceCount = currentEntry?.relatedStoryCount ?: 0
    )
    val openRelatedSource: (Long) -> Unit = { articleId ->
        val page = if (routeArguments.storyOnly) navigation.entries.indexOfFirst { it.id == articleId } else -1
        if (page >= 0) {
            feedbackScope.launch { pagerState.animateScrollToPage(page) }
        } else {
            viewModel.onReaderPaused()
            navController.navigate(Routes.storyArticle(articleId))
        }
    }
    val topBarActions = ArticleScreenTopBarActions(
        onShowRelatedSources = { currentEntry?.let { relatedSourcesViewModel.show(it.id) } },
        onOpenTextSize = { textSizeSheetVisible = true },
        onToggleRead = { viewModel.toggleReadStatus(navigation.currentIndex) },
        onBack = { navController.popBackStack() },
        onToggleWebView = {
            if (!isWebViewMode) {
                currentEntry?.let { viewModel.recordInteraction(it.id, ArticleInteraction.OPENED_WEB_VIEW) }
            }
            isWebViewMode = !isWebViewMode
        },
        onShare = {
            currentEntry?.takeIf { it.url.isExternalArticleUrl() }?.let { entry ->
                viewModel.recordInteraction(entry.id, ArticleInteraction.SHARED)
                dispatchEffect(ArticleRouteEffect.ShareArticle(entry.title, entry.url))
            }
        },
        onOpenInChrome = {
            currentEntry?.url?.let(openArticleInChrome)
        },
        onInvokeTts = {
            if (ttsState.articleId != null) {
                ttsPlayerSheetVisible = true
            } else {
                currentEntry?.takeIf {
                    ttsContentState == ArticleTtsContentState.AVAILABLE
                }?.let { playArticleTts(it) }
            }
        },
        onBypassPaywall = { method ->
            currentEntry?.url?.let { url -> openArticleThroughPaywall(url, method) }
        },
        onOpenPaywallMethodPicker = { paywallMethodPickerVisible = true },
        onSwitchToFeed = { isWebViewMode = false },
        onMarkUnreadAsReadUpTo = {
            currentEntry?.let { entry ->
                viewModel.markUnreadAsReadUpTo(routeArguments.feedId, entry) { count, undo ->
                    feedbackScope.launch {
                        snackbarHostState.showFeedback(
                            FeedbackRequest(
                                message = context.resources.getQuantityString(
                                    R.plurals.main_marked_articles_read,
                                    count,
                                    count
                                ),
                                kind = FeedbackKind.UNDO,
                                actionLabel = undoLabel,
                                onAction = undo
                            )
                        )
                    }
                }
            }
        }
    )
    val pagerBindings = ArticlePagerBindings(
        state = uiState,
        bionicReadingEnabled = displayPreferences.bionicReadingEnabled,
        articleImageLoader = articleImageLoader,
        coilImageLoader = coilImageLoader,
        remoteResourcePolicy = remoteResourcePolicy,
        onReadingProgressChanged = viewModel::saveReadingProgress,
        onReadingCompleted = viewModel::completeReading,
        onRetryContent = viewModel::retryContent,
        onEffect = dispatchEffect,
        onAiOverview = if (ai.featuresEnabled) viewModel::generateAiOverview else null,
        onAiArticleSummary = if (ai.featuresEnabled) viewModel::generateAiArticleSummary else null,
        onAnalyzeCredibility = if (ai.featuresEnabled) viewModel::analyzeCredibility else null,
        defaultPaywallBypassMethod = configuredPaywallBypassMethod,
        canUsePaywallBypass = { url ->
            url.isExternalArticleUrl() && !paywallBypassService.isPaywallBypassUrl(url)
        },
        onShowRelatedSources = relatedSourcesViewModel::show,
        onOpenInChrome = openArticleInChrome,
        onBypassPaywall = openArticleThroughPaywall,
        ttsStartAnchors = ttsStartAnchors,
        onReadAloudFromParagraph = readArticleAloudFromParagraph
    )
    ArticleScreenPresentation(
        state = ArticleScreenPresentationState(
            navigation = navigation,
            content = content,
            ai = ai,
            currentEntry = currentEntry,
            currentWebViewActive = currentWebViewActive,
            textScale = textScale,
            topBar = topBarState,
            topBarActions = topBarActions,
            pagerState = pagerState,
            pagerBindings = pagerBindings,
            bottomContentPadding = articleBottomContentPadding,
            snackbarHostState = snackbarHostState,
            ttsState = ttsState,
            ttsPlayerContentState = ttsPlayerContentState,
            ttsPlayerSheetVisible = ttsPlayerSheetVisible,
            temporaryTtsModel = temporaryTtsModel,
            configuredTtsModel = configuredTtsModel,
            ttsModelStatuses = ttsModelStatuses,
            paywallMethodPickerVisible = paywallMethodPickerVisible,
            defaultPaywallBypassMethod = configuredPaywallBypassMethod
        ),
        actions = ArticleScreenPresentationActions(
            onRetryNavigation = { reloadArticleList() },
            onGenerateAiOverview = viewModel::generateAiOverview,
            onClearOverviewError = viewModel::clearOverviewError,
            onGenerateAiArticleSummary = viewModel::generateAiArticleSummary,
            onClearArticleSummaryError = viewModel::clearArticleSummaryError,
            onRetryContent = viewModel::retryContent,
            onClearContentError = viewModel::clearContentError,
            onAnalyzeCredibility = { id ->
                viewModel.analyzeCredibility(id, forceRefresh = true)
            },
            onClearScoreError = viewModel::clearScoreError,
            onOpenTtsPlayer = { ttsPlayerSheetVisible = true },
            onPauseTts = ttsController::pause,
            onResumeTts = ttsController::resume,
            onSkipToPreviousTtsParagraph = ttsController::skipToPreviousParagraph,
            onSkipToNextTtsParagraph = ttsController::skipToNextParagraph,
            onStopTts = {
                ttsPlayerSheetVisible = false
                ttsController.stop()
            },
            onTtsMiniPlayerSizeChanged = { height ->
                if (ttsMiniPlayerHeightPx != height) ttsMiniPlayerHeightPx = height
            },
            onTemporaryTtsModelChanged = { model ->
                ttsController.stop()
                temporaryTtsModel = model
            },
            onRetryTts = retryTts,
            onDismissTtsPlayer = { ttsPlayerSheetVisible = false },
            onSelectPaywallMethod = { method ->
                paywallMethodPickerVisible = false
                currentEntry?.url?.let { url -> openArticleThroughPaywall(url, method) }
            },
            onDismissPaywallPicker = { paywallMethodPickerVisible = false }
        )
    )
    RelatedSourcesSheet(relatedSourcesViewModel, onOpen = openRelatedSource)
    if (textSizeSheetVisible) {
        ArticleTextSizeSheet(
            textScale = textScale,
            onTextScaleChange = viewModel::setTextScale,
            onDismiss = { textSizeSheetVisible = false }
        )
    }
}

@Composable
private fun rememberTtsContentState(content: String?, loaded: Boolean): ArticleTtsContentState =
    key(content, loaded) {
        produceState(ArticleTtsContentState.LOADING) {
            value = withContext(Dispatchers.Default) { articleTtsContentState(content, loaded) }
        }.value
    }
