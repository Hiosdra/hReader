package com.hiosdra.hreader.presentation.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import coil3.ImageLoader as CoilImageLoader
import com.hiosdra.hreader.presentation.article.ArticleScreen
import com.hiosdra.hreader.presentation.briefing.BriefingScreen
import com.hiosdra.hreader.presentation.curation.CurationScreen
import com.hiosdra.hreader.presentation.digest.DayDigestBadgesViewModel
import com.hiosdra.hreader.presentation.digest.DigestScreen
import com.hiosdra.hreader.core.application.port.out.ArticleImageDownloader
import com.hiosdra.hreader.core.application.port.out.ArticleImageLoader
import com.hiosdra.hreader.core.application.port.out.ArticleImageSharer
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlayer
import com.hiosdra.hreader.core.application.port.out.AiPreferences
import com.hiosdra.hreader.core.application.port.out.BackendPreferences
import com.hiosdra.hreader.core.application.port.out.ErrorReporter
import com.hiosdra.hreader.core.application.port.out.GemmaModelDownloadRequester
import com.hiosdra.hreader.core.application.port.out.GemmaModelGateway
import com.hiosdra.hreader.core.application.port.out.GemmaModelLifecycle
import com.hiosdra.hreader.core.application.port.out.NetworkStatus
import com.hiosdra.hreader.core.application.port.out.PaywallBypass
import com.hiosdra.hreader.core.application.port.out.PerformancePreferences
import com.hiosdra.hreader.core.application.port.out.PreferenceWriteBarrier
import com.hiosdra.hreader.core.application.port.out.ReaderPreferences
import com.hiosdra.hreader.core.application.port.out.RemoteResourcePolicy
import com.hiosdra.hreader.core.application.port.out.TtsPreferences
import com.hiosdra.hreader.core.application.port.out.TtsModelDownloadRequester
import com.hiosdra.hreader.core.application.port.out.TtsModelGateway
import com.hiosdra.hreader.presentation.feeds.FeedDetailScreen
import com.hiosdra.hreader.presentation.feeds.FeedsViewModel
import com.hiosdra.hreader.presentation.feeds.SubscriptionsDrawer
import com.hiosdra.hreader.presentation.feeds.rememberSubscriptionsDrawerState
import com.hiosdra.hreader.presentation.feeds.add.AddFeedScreen
import com.hiosdra.hreader.presentation.main.MainScreen
import com.hiosdra.hreader.presentation.main.MainViewModel
import com.hiosdra.hreader.presentation.onboarding.ServerSetupScreen
import com.hiosdra.hreader.presentation.onboarding.SentryConsentScreen
import com.hiosdra.hreader.presentation.settings.SettingsScreen
import com.hiosdra.hreader.presentation.settings.LicensesScreen
import com.hiosdra.hreader.presentation.settings.TtsSettingsScreen
import com.hiosdra.hreader.presentation.sync.SyncHealthScreen
import com.hiosdra.hreader.presentation.theme.MotionDuration
import com.hiosdra.hreader.R
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import java.time.LocalDate

@Composable
fun AppNavigation(
    navController: NavHostController = rememberNavController(),
    entryPoint: EntryPoint = EntryPoint.ArticleList,
    backendPreferences: BackendPreferences = koinInject(),
    preferenceWriteBarrier: PreferenceWriteBarrier = koinInject(),
    readerPreferences: ReaderPreferences = koinInject(),
    ttsPreferences: TtsPreferences = koinInject(),
    aiPreferences: AiPreferences = koinInject(),
    performancePreferences: PerformancePreferences = koinInject(),
    errorReporter: ErrorReporter = koinInject(),
    ttsModelManager: TtsModelGateway = koinInject(),
    ttsModelDownloadScheduler: TtsModelDownloadRequester = koinInject(),
    gemmaModelManager: GemmaModelGateway = koinInject(),
    gemmaModelDownloadScheduler: GemmaModelDownloadRequester = koinInject(),
    gemmaModelLifecycle: GemmaModelLifecycle = koinInject(),
    paywallBypass: PaywallBypass = koinInject(),
    articleTtsPlayer: ArticleTtsPlayer = koinInject(),
    articleImageLoader: ArticleImageLoader = koinInject(),
    coilImageLoader: CoilImageLoader = koinInject(),
    remoteResourcePolicy: RemoteResourcePolicy = koinInject(),
    articleImageSharer: ArticleImageSharer = koinInject(),
    articleImageDownloader: ArticleImageDownloader = koinInject(),
    networkStatus: NetworkStatus = koinInject()
) {
    var preferencesReady by remember { mutableStateOf(false) }
    LaunchedEffect(preferenceWriteBarrier) {
        try {
            preferenceWriteBarrier.awaitReady()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
        }
        preferencesReady = true
    }
    if (!preferencesReady) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val configured = remember { backendPreferences.hasBackendCredentials() }
    val hasSentryChoice = remember { errorReporter.hasExplicitChoice() }
    val destinationAfterConsent = remember(entryPoint) {
        if (entryPoint is EntryPoint.AddFeed) Routes.addFeed(entryPoint.url) else Routes.MAIN
    }
    val startDestination = remember(entryPoint, configured, hasSentryChoice) {
        when {
            !configured -> Routes.SERVER_SETUP
            !hasSentryChoice -> Routes.SENTRY_CONSENT
            entryPoint is EntryPoint.AddFeed -> Routes.addFeed(entryPoint.url)
            else -> Routes.MAIN
        }
    }
    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = {
            fadeIn(animationSpec = tween(MotionDuration.scaled(MotionDuration.STANDARD))) +
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Left,
                    animationSpec = tween(MotionDuration.scaled(MotionDuration.STANDARD))
                )
        },
        exitTransition = {
            fadeOut(animationSpec = tween(MotionDuration.scaled(MotionDuration.EXIT))) +
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Left,
                    animationSpec = tween(MotionDuration.scaled(MotionDuration.EXIT))
                )
        },
        popEnterTransition = {
            fadeIn(animationSpec = tween(MotionDuration.scaled(MotionDuration.STANDARD))) +
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = tween(MotionDuration.scaled(MotionDuration.STANDARD))
                )
        },
        popExitTransition = {
            fadeOut(animationSpec = tween(MotionDuration.scaled(MotionDuration.EXIT))) +
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = tween(MotionDuration.scaled(MotionDuration.EXIT))
                )
        }
    ) {
        composable(Routes.SERVER_SETUP) {
            ServerSetupScreen(
                settingsViewModel = koinViewModel(),
                onSetupFinished = {
                    val nextDestination = if (errorReporter.hasExplicitChoice()) {
                        destinationAfterConsent
                    } else {
                        Routes.SENTRY_CONSENT
                    }
                    navController.navigate(nextDestination) {
                        popUpTo(Routes.SERVER_SETUP) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.SENTRY_CONSENT) {
            SentryConsentScreen(
                errorReporter = errorReporter,
                onChoiceSaved = {
                    navController.navigate(destinationAfterConsent) {
                        popUpTo(Routes.SENTRY_CONSENT) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.MAIN) {
            MainWithSubscriptions(
                navController = navController,
                mainViewModel = koinViewModel(),
                feedsViewModel = koinViewModel(),
                networkStatus = networkStatus
            )
        }
        composable(
            route = Routes.ADD_FEED,
            arguments = listOf(
                navArgument("url") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) { backStackEntry ->
            AddFeedScreen(
                navController = navController,
                initialUrl = backStackEntry.arguments?.getString("url"),
                addFeedViewModel = koinViewModel(),
                onNavigateBack = {
                    if (!navController.popBackStack()) {
                        navController.navigate(Routes.MAIN) {
                            popUpTo(navController.graph.id) { inclusive = true }
                        }
                    }
                }
            )
        }
        composable(
            route = Routes.ARTICLE,
            arguments = listOf(
                navArgument("feedId") {
                    type = NavType.LongType
                    defaultValue = Routes.FEED_ID_NONE
                },
                navArgument("startId") { type = NavType.LongType },
                navArgument("includeRead") {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument("session") {
                    type = NavType.LongType
                    defaultValue = 0L
                }
            )
        ) { backStackEntry ->
            val routeArguments = backStackEntry.arguments.toArticleRouteArguments()
            if (routeArguments == null) {
                Text(text = stringResource(R.string.article_load_error))
            } else {
                ArticleScreen(
                    navController = navController,
                    routeArguments = routeArguments,
                    paywallBypassService = paywallBypass,
                    ttsModelManager = ttsModelManager,
                    ttsController = articleTtsPlayer,
                    articleImageLoader = articleImageLoader,
                    coilImageLoader = coilImageLoader,
                    remoteResourcePolicy = remoteResourcePolicy,
                    articleImageSharer = articleImageSharer,
                    articleImageDownloader = articleImageDownloader,
                    viewModel = koinViewModel()
                )
            }
        }
        composable(
            route = Routes.FEED,
            arguments = listOf(
                navArgument("feedId") { type = NavType.LongType }
            )
        ) { backStackEntry ->
            val feedId = backStackEntry.arguments?.getLong("feedId")
            if (feedId != null) {
                FeedDetailScreen(
                    feedId = feedId,
                    navController = navController,
                    viewModel = koinViewModel()
                )
            } else {
                Text(text = stringResource(R.string.feeds_not_found))
            }
        }
        composable(Routes.SETTINGS) { _ ->
            SettingsScreen(
                navController = navController,
                settingsViewModel = koinViewModel(),
                readingHistoryViewModel = koinViewModel(),
                onSignedOut = {
                    navController.navigate(Routes.SERVER_SETUP) {
                        popUpTo(Routes.MAIN) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.TTS_SETTINGS) {
            TtsSettingsScreen(
                navController = navController,
                ttsPreferences = ttsPreferences,
                ttsModelManager = ttsModelManager,
                ttsModelDownloadScheduler = ttsModelDownloadScheduler
            )
        }
        composable(Routes.LICENSES) {
            LicensesScreen(navController = navController)
        }
        composable(Routes.SYNC_HEALTH) {
            SyncHealthScreen(
                navController = navController,
                viewModel = koinViewModel()
            )
        }
        composable(
            route = Routes.BRIEFING,
            arguments = listOf(navArgument("feedId") { type = NavType.LongType })
        ) { entry ->
            val feedId = entry.arguments?.getLong("feedId") ?: Routes.FEED_ID_NONE
            BriefingScreen(
                viewModel = koinViewModel { parametersOf(feedId) },
                onBack = { navController.popBackStack() },
                onOpen = { id ->
                    navController.navigate(
                        Routes.article(
                            feedId = null,
                            startArticleId = id,
                            includeRead = true,
                            sessionStartMillis = System.currentTimeMillis()
                        )
                    )
                }
            )
        }
        composable(Routes.CURATION) {
            CurationScreen(
                viewModel = koinViewModel(),
                onBack = { navController.popBackStack() },
                onOpenDigest = { date -> navController.navigate(Routes.digest(date)) }
            )
        }
        composable(
            route = Routes.DIGEST,
            arguments = listOf(navArgument("date") { type = NavType.StringType })
        ) { backStackEntry ->
            val date = backStackEntry.arguments?.getString("date")
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (date == null) {
                Text(text = stringResource(R.string.feeds_not_found))
                return@composable
            }
            DigestScreen(
                viewModel = koinViewModel(key = "digest-$date") { parametersOf(date) },
                onBack = { navController.popBackStack() },
                onOpenArticle = { entryId ->
                    navController.navigate(
                        Routes.article(
                            feedId = null,
                            startArticleId = entryId,
                            includeRead = true,
                            sessionStartMillis = System.currentTimeMillis()
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun MainWithSubscriptions(
    navController: NavHostController,
    mainViewModel: MainViewModel,
    feedsViewModel: FeedsViewModel,
    networkStatus: NetworkStatus,
    digestBadgesViewModel: DayDigestBadgesViewModel = koinViewModel()
) {
    val digestOverview by digestBadgesViewModel.overview.collectAsStateWithLifecycle()
    val drawerState = rememberSubscriptionsDrawerState()
    val scope = rememberCoroutineScope()
    var selectedFeedId by rememberSaveable { mutableStateOf<Long?>(null) }

    BackHandler(enabled = selectedFeedId != null) { selectedFeedId = null }

    val onFeedMarkedRead: (Long) -> Unit = { markedFeedId ->
        if (selectedFeedId == markedFeedId) {
            selectedFeedId = feedsViewModel.nextFeedId(markedFeedId)
        }
    }

    SubscriptionsDrawer(
        drawerState = drawerState,
        selectedFeedId = selectedFeedId,
        onSelectFeed = { selected -> selectedFeedId = selected },
        onFeedDetails = { navController.navigate(Routes.feed(it)) },
        onAddFeed = { navController.navigate(Routes.addFeed()) },
        viewModel = feedsViewModel,
        networkStatus = networkStatus,
        gesturesEnabled = true
    ) {
        MainScreen(
            navController = navController,
            onOpenSubscriptions = { scope.launch { drawerState.open() } },
            feedId = selectedFeedId,
            viewModel = mainViewModel,
            onLeaveFeed = { selectedFeedId = null },
            onFeedMarkedRead = onFeedMarkedRead,
            digestOverview = digestOverview
        )
    }
}
