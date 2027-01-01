package com.hiosdra.hreader.presentation.settings

import com.hiosdra.hreader.presentation.components.ReadableWidth
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.text.resolve
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FilledTonalButton
import com.hiosdra.hreader.core.domain.model.BackendType
import com.hiosdra.hreader.core.application.ai.GemmaModelStatus
import com.hiosdra.hreader.presentation.components.rememberNotificationPermissionRequest
import com.hiosdra.hreader.core.application.observability.SyncPerformanceOperation
import com.hiosdra.hreader.core.application.observability.SyncPerformanceRecord
import com.hiosdra.hreader.presentation.navigation.Routes
import com.hiosdra.hreader.presentation.network.LocalNetworkPermissionEffect
import com.hiosdra.hreader.presentation.theme.Motion

@Composable
internal fun DemoServerSection(state: ServerSettingsUiState, onLeave: () -> Unit) {
    SettingsCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.demo_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            state.statusMessage?.let { Text(it.resolve(), color = MaterialTheme.colorScheme.error) }
            if (state.isSwitchingBackend) LinearProgressIndicator(Modifier.fillMaxWidth())
            FilledTonalButton(
                enabled = !state.isSwitchingBackend,
                onClick = onLeave,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.leave_demo))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    navController: NavController? = null,
    onSignedOut: () -> Unit = {},
    settingsViewModel: SettingsViewModel,
    readingHistoryViewModel: ReadingHistoryViewModel
) {
    val readingHistory by readingHistoryViewModel.uiState.collectAsStateWithLifecycle()
    val serverSettings by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val openRouterApiKey by settingsViewModel.openRouterApiKey.collectAsStateWithLifecycle()
    val aiModels by settingsViewModel.aiModels.collectAsStateWithLifecycle()
    val offline by settingsViewModel.offline.collectAsStateWithLifecycle()
    val sync by settingsViewModel.sync.collectAsStateWithLifecycle()
    val storage by settingsViewModel.storage.collectAsStateWithLifecycle()
    val preferences by settingsViewModel.preferences.collectAsStateWithLifecycle()
    val isOnline by settingsViewModel.isOnline.collectAsStateWithLifecycle()
    val gemma by settingsViewModel.gemma.collectAsStateWithLifecycle()
    val performanceRecords by settingsViewModel.performanceRecords.collectAsStateWithLifecycle()
    val currentRoute = navController?.currentBackStackEntryAsState()?.value?.destination?.route
    val context = LocalContext.current
    val actions = remember(settingsViewModel) { settingsViewModel.actions }
    val requestNotificationPermission = rememberNotificationPermissionRequest()
    var openPageName by rememberSaveable { mutableStateOf<String?>(null) }
    val openPage = openPageName?.let { name -> SettingsPage.entries.firstOrNull { it.name == name } }
    var showPerformanceDialog by remember { mutableStateOf(false) }
    var showBypassDialog by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    LaunchedEffect(currentRoute) {
        settingsViewModel.refreshPreferences()
        actions.gemma.onRefreshPreflight()
    }
    LaunchedEffect(serverSettings.signOutCompleted) {
        if (serverSettings.signOutCompleted) onSignedOut()
    }
    val usesOpenRouter = openRouterApiKey.isNotBlank() || openPage == SettingsPage.CLOUD_AI
    LaunchedEffect(usesOpenRouter, preferences.smartFeaturesEnabled) {
        if (usesOpenRouter && preferences.smartFeaturesEnabled) actions.ai.onOpened()
    }
    LocalNetworkPermissionEffect(
        isNeeded = serverSettings.needsLocalNetworkAccess,
        onAnswered = settingsViewModel::onLocalNetworkAccessAnswered
    )
    BackHandler(enabled = openPage != null) { openPageName = null }

    val enabled = stringResource(R.string.settings_state_enabled)
    val disabled = stringResource(R.string.settings_state_disabled)
    val notConfigured = stringResource(R.string.secret_not_configured)
    val summaries = mapOf(
        SettingsPage.SERVER to listOfNotNull(
            stringResource(serverSettings.backendType.displayNameRes),
            notConfigured.takeUnless { serverSettings.hasAllFields }
        ).joinToString(" · "),
        SettingsPage.SYNC to formatInterval(sync.intervalMinutes),
        SettingsPage.TRAVEL to offlineSettingsSummary(offline),
        SettingsPage.READING to stringResource(preferences.ttsModel.displayNameRes),
        SettingsPage.LOCAL_AI to stringResource(gemma.status.labelRes()),
        SettingsPage.CLOUD_AI to if (openRouterApiKey.isBlank()) notConfigured else aiModels.selectedModelName,
        SettingsPage.PRIVACY to "${stringResource(R.string.reading_history_title)}: ${if (readingHistory.enabled) enabled else disabled}",
        SettingsPage.STORAGE to (
            storage.snapshot?.let { snapshot ->
                stringResource(R.string.storage_app_usage, Formatter.formatShortFileSize(context, snapshot.appBytes))
            } ?: stringResource(if (storage.isLoading) R.string.storage_refreshing else R.string.settings_group_storage_summary)
            ),
        SettingsPage.LICENSES to stringResource(R.string.settings_licenses_summary)
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    AnimatedContent(
                        targetState = openPage,
                        transitionSpec = { Motion.contentFade() },
                        label = "settings title"
                    ) { page ->
                        Text(
                            stringResource(page?.titleRes ?: R.string.settings_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (openPage != null) openPageName = null else navController?.popBackStack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { paddingValues ->
        val pagePadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
        val homeListState = rememberLazyListState()
        AnimatedContent(
            targetState = openPage,
            transitionSpec = { Motion.screen(forward = targetState != null) },
            label = "settings page"
        ) { page ->
            ReadableWidth(Modifier.fillMaxSize(), pagePadding) { readablePadding ->
                if (page == null) {
                    SettingsHome(
                        summaries = summaries,
                        onOpen = { selected ->
                            if (selected == SettingsPage.LICENSES) navController?.navigate(Routes.LICENSES)
                            else openPageName = selected.name
                        },
                        contentPadding = readablePadding,
                        listState = homeListState,
                        isDemo = serverSettings.backendType == BackendType.DEMO,
                        smartFeaturesEnabled = preferences.smartFeaturesEnabled,
                        modifier = Modifier.padding(paddingValues)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .padding(paddingValues)
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(readablePadding),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        when (page) {
                            SettingsPage.SERVER -> if (serverSettings.backendType == BackendType.DEMO) {
                                DemoServerSection(serverSettings, actions.localData.onSignOut)
                            } else {
                                SettingsCard {
                                    BackendServerFields(
                                        state = serverSettings,
                                        onBackendTypeChange = { backendType ->
                                            requestNotificationPermission {
                                                actions.server.onBackendTypeRequested(backendType)
                                            }
                                        },
                                        onServerUrlChange = actions.server.onServerUrlChange,
                                        onUsernameChange = actions.server.onUsernameChange,
                                        onSecretChange = actions.server.onSecretChange,
                                        onTestConnection = actions.server.onTestConnection,
                                        onApplySettings = actions.server.onApplySettings,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                                LocalDataSection(
                                    state = sync,
                                    canSignOut = serverSettings.hasAllFields,
                                    isBusy = serverSettings.isSwitchingBackend,
                                    onResyncFromScratch = {
                                        requestNotificationPermission(actions.localData.onResyncFromScratch)
                                    },
                                    onSignOut = { showSignOutDialog = true }
                                )
                            }

                            SettingsPage.SYNC -> SettingsCard {
                                SyncSection(
                                    state = sync,
                                    onIntervalChange = actions.sync.onIntervalChange,
                                    onSyncModeChange = actions.sync.onSyncModeChange,
                                    onUnmeteredOnlyChange = actions.sync.onUnmeteredOnlyChange,
                                    onSyncWhileRoamingChange = actions.sync.onSyncWhileRoamingChange,
                                    onQuietHoursEnabledChange = actions.sync.onQuietHoursEnabledChange,
                                    onQuietHoursChange = actions.sync.onQuietHoursChange,
                                    onOpenFreshness = { navController?.navigate(Routes.SYNC_HEALTH) }
                                )
                            }

                            SettingsPage.TRAVEL -> TravelModeSettingsSection(
                                offline = offline,
                                sync = sync,
                                isOnline = isOnline,
                                actions = actions.offline,
                                requestNotificationPermission = requestNotificationPermission
                            )

                            SettingsPage.READING -> ReadingSettingsSection(
                                bionicReadingEnabled = preferences.bionicReadingEnabled,
                                onBionicReadingChange = actions.preferences.onBionicReadingChange,
                                selectedTtsModel = preferences.ttsModel,
                                selectedBypassMethod = preferences.paywallBypassMethod,
                                onOpenTts = { navController?.navigate(Routes.TTS_SETTINGS) },
                                onOpenBypass = { showBypassDialog = true }
                            )

                            SettingsPage.LOCAL_AI -> GemmaSettingsSection(
                                state = gemma,
                                backend = preferences.gemmaBackend,
                                onBackendChange = actions.preferences.onGemmaBackendChange,
                                unmeteredOnly = preferences.gemmaDownloadOnUnmeteredOnly,
                                onUnmeteredOnlyChange = actions.preferences.onGemmaDownloadOnUnmeteredOnlyChange,
                                actions = actions.gemma,
                                onRequestNotifications = requestNotificationPermission
                            )

                            SettingsPage.CLOUD_AI -> {
                                Text(
                                    text = stringResource(R.string.article_ai_cloud_summary_privacy),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                AiSettingsSection(
                                    credibilityScoreEnabled = preferences.credibilityScoreEnabled,
                                    onCredibilityScoreChange = actions.preferences.onCredibilityScoreChange,
                                    openRouterApiKey = openRouterApiKey,
                                    onOpenRouterApiKeyChange = actions.ai.onOpenRouterApiKeyChange,
                                    aiModels = aiModels,
                                    onOpenModelPicker = { showModelSheet = true }
                                )
                            }

                            SettingsPage.PRIVACY -> {
                                DiagnosticsSettingsSection(
                                    errorReportingEnabled = preferences.errorReportingEnabled,
                                    onErrorReportingChange = actions.preferences.onErrorReportingChange,
                                    smartFeaturesEnabled = preferences.smartFeaturesEnabled,
                                    onSmartFeaturesChange = actions.preferences.onSmartFeaturesChange,
                                    onShowPerformance = {
                                        actions.preferences.onLoadPerformanceRecords()
                                        showPerformanceDialog = true
                                    }
                                )
                                ReadingHistorySection(
                                    state = readingHistory,
                                    onEnabledChange = readingHistoryViewModel::setEnabled,
                                    onExport = readingHistoryViewModel::exportTo,
                                    onImport = readingHistoryViewModel::importFrom,
                                    onClear = readingHistoryViewModel::clear
                                )
                            }

                            SettingsPage.STORAGE -> StorageSettingsSection(
                                state = storage,
                                onRefresh = actions.storage.onRefresh,
                                onCleanup = actions.storage.onCleanup
                            )

                            SettingsPage.LICENSES -> Unit
                        }
                    }
                }
            }
        }

        serverSettings.pendingBackendType?.let { target ->
            BackendSwitchDialog(
                currentBackend = serverSettings.backendType,
                targetBackend = target,
                onConfirm = actions.server.onConfirmBackendSwitch,
                onDismiss = actions.server.onCancelBackendSwitch
            )
        }
        if (showBypassDialog) {
            PaywallBypassDialog(
                selected = preferences.paywallBypassMethod,
                onSelect = { method ->
                    actions.preferences.onPaywallBypassMethodChange(method)
                    showBypassDialog = false
                },
                onDismiss = { showBypassDialog = false }
            )
        }
        if (showModelSheet) {
            AiModelSheet(
                state = aiModels,
                onSearchQueryChange = actions.ai.onModelSearchQueryChange,
                onFreeOnlyChange = actions.ai.onFreeOnlyChange,
                onReload = actions.ai.onReloadModels,
                onModelSelected = { model ->
                    actions.ai.onModelSelected(model)
                    showModelSheet = false
                },
                onDismiss = { showModelSheet = false }
            )
        }
        if (showPerformanceDialog) {
            PerformanceInfoDialog(
                performanceRecords = performanceRecords,
                onDismiss = { showPerformanceDialog = false },
                onClearRecords = actions.preferences.onClearPerformanceRecords
            )
        }
        if (showSignOutDialog) {
            AlertDialog(
                onDismissRequest = { showSignOutDialog = false },
                title = { Text(stringResource(R.string.settings_sign_out_title)) },
                text = { Text(stringResource(R.string.settings_sign_out_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showSignOutDialog = false
                            actions.localData.onSignOut()
                        },
                        enabled = !serverSettings.isSwitchingBackend
                    ) {
                        Text(stringResource(R.string.action_sign_out))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSignOutDialog = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

private fun GemmaModelStatus.labelRes(): Int = when (this) {
    GemmaModelStatus.Available -> R.string.ai_model_ready
    GemmaModelStatus.NotInstalled -> R.string.ai_model_not_downloaded
    is GemmaModelStatus.Downloading -> R.string.ai_model_downloading
    is GemmaModelStatus.Failed -> R.string.ai_model_install_failed
}

@Composable
private fun PerformanceInfoDialog(
    performanceRecords: List<SyncPerformanceRecord>,
    onDismiss: () -> Unit,
    onClearRecords: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.settings_sync_performance),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            LazyColumn {
                if (performanceRecords.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.settings_no_performance),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    items(performanceRecords) { record ->
                        PerformanceRecordItem(record)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            Row {
                if (performanceRecords.isNotEmpty()) {
                    TextButton(onClick = onClearRecords) {
                        Text(stringResource(R.string.action_clear_all))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    )
}

@Composable
private fun PerformanceRecordItem(record: SyncPerformanceRecord) {
    val locale = LocalLocale.current.platformLocale
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(record.operationLabelRes()),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = record.durationLabel(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = record.timestampLabel(locale),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        record.batchSize?.let { batchSize ->
            record.totalArticles?.let { totalArticles ->
                Text(
                    text = pluralStringResource(
                        R.plurals.settings_articles_batches,
                        totalArticles,
                        totalArticles,
                        batchSize
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        record.isIncremental?.let { isIncremental ->
            val syncInfo = record.lastSyncHoursAgo?.let { hours ->
                stringResource(
                    if (isIncremental) R.string.settings_incremental_sync else R.string.settings_full_sync,
                    hours
                )
            } ?: stringResource(
                if (isIncremental) R.string.settings_incremental_sync_plain else R.string.settings_full_sync_plain
            )
            Text(
                text = syncInfo,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        record.requestCount?.let { requestCount ->
            Text(
                text = stringResource(
                    R.string.settings_network_metrics,
                    requestCount,
                    record.errorCount ?: 0,
                    record.totalBytes ?: 0L,
                    record.throughputBytesPerSecond ?: 0L,
                    record.averageResponseMs ?: 0L,
                    record.maxConcurrentRequests ?: 0
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SyncPerformanceRecord.durationLabel(): String = when {
    durationMs < 1000 -> stringResource(R.string.settings_duration_milliseconds, durationMs)
    durationMs < 60000 -> stringResource(R.string.settings_duration_seconds, durationMs / 1000.0)
    else -> stringResource(R.string.settings_duration_minutes, durationMs / 60000.0)
}

private fun SyncPerformanceRecord.timestampLabel(locale: java.util.Locale): String =
    java.text.DateFormat.getDateTimeInstance(
        java.text.DateFormat.MEDIUM,
        java.text.DateFormat.MEDIUM,
        locale
    ).format(java.util.Date(timestamp))

private fun SyncPerformanceRecord.operationLabelRes(): Int = when (operationName) {
    SyncPerformanceOperation.ARTICLE_PAGES.key -> R.string.settings_operation_article_pages
    SyncPerformanceOperation.OFFLINE_BACKLOG_TOP_UP.key -> R.string.settings_operation_offline_backlog_top_up
    SyncPerformanceOperation.FULL_PAGE_PREFETCH.key -> R.string.settings_operation_full_page_prefetch
    SyncPerformanceOperation.ARTICLE_REFRESH.key -> R.string.settings_operation_article_refresh
    SyncPerformanceOperation.ORPHANED_CONTENT_CLEANUP.key -> R.string.settings_operation_orphaned_content_cleanup
    SyncPerformanceOperation.ARTICLE_CONTENT_PREFETCH.key -> R.string.settings_operation_article_content_prefetch
    SyncPerformanceOperation.ARTICLE_IMAGES_DOWNLOAD.key -> R.string.notification_images_text
    SyncPerformanceOperation.ENCLOSURE_IMAGES_DOWNLOAD.key -> R.string.settings_operation_enclosure_images_download
    SyncPerformanceOperation.BATCH_PROCESSING.key -> R.string.settings_operation_batch_processing
    SyncPerformanceOperation.ARTICLE_RECONCILIATION.key -> R.string.settings_operation_article_reconciliation
    SyncPerformanceOperation.INCREMENTAL_SYNC.key -> R.string.settings_operation_incremental_sync
    SyncPerformanceOperation.FULL_SYNC.key -> R.string.settings_operation_full_sync
    else -> R.string.settings_operation_other
}

@Composable
private fun offlineSettingsSummary(state: OfflineUiState): String {
    val readiness = state.readiness
    if (readiness.offlineTargetCount == 0) return stringResource(R.string.offline_nothing_available)
    return stringResource(R.string.settings_offline_summary, readiness.storedContentCount, readiness.offlineTargetCount)
}
