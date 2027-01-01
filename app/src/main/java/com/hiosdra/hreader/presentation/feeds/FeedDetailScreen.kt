package com.hiosdra.hreader.presentation.feeds

import androidx.compose.runtime.LaunchedEffect
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.hiosdra.hreader.presentation.navigation.openChromeCustomTab
import com.hiosdra.hreader.presentation.feedback.FeedbackRequest
import com.hiosdra.hreader.presentation.feedback.showFeedback
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.domain.service.cleanUrl
import com.hiosdra.hreader.presentation.settings.SettingsCard
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedDetailScreen(feedId: Long, navController: NavController, viewModel: FeedsViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val feed = uiState.feeds.find { it.id == feedId }
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMessage = stringResource(R.string.article_copied)

    val hasContentModes = !uiState.isDemo && feed?.contentMode != null
    LaunchedEffect(feedId, hasContentModes) {
        if (hasContentModes) viewModel.assessContent(feedId)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = feed?.title ?: stringResource(R.string.feeds_detail_title),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
        ) {
            uiState.message?.let { message ->
                FeedActionFeedback(
                    message = message,
                    isError = uiState.messageIsError,
                    canRetry = uiState.messageCanRetry,
                    onRetry = viewModel::retryLastAction,
                    onDismiss = viewModel::dismissMessage
                )
            }
            if (feed != null) {
                if (!uiState.isDemo) SettingsCard {
                    Column {
                        FeedAddress(
                            label = stringResource(R.string.feeds_site_url),
                            value = feed.siteUrl,
                            onCopy = {
                                copyUrl(context, feed.siteUrl.orEmpty())
                                scope.launch {
                                    snackbarHostState.showFeedback(FeedbackRequest(message = copiedMessage))
                                }
                            }
                        )
                        FeedDivider()
                        FeedAddress(
                            label = stringResource(R.string.feeds_feed_url),
                            value = feed.feedUrl,
                            onCopy = {
                                copyUrl(context, feed.feedUrl.orEmpty())
                                scope.launch {
                                    snackbarHostState.showFeedback(FeedbackRequest(message = copiedMessage))
                                }
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                if (hasContentModes) feed.contentMode?.let { mode ->
                    FeedContentModeCard(
                        selected = mode,
                        assessment = uiState.contentAssessments[feed.id],
                        enabled = !uiState.isBusy,
                        onSelect = { viewModel.setContentMode(feed.id, it) }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
                if (uiState.smartFeaturesEnabled && !uiState.isDemo) {
                    SettingsCard {
                        Column {
                            FeedSwitchSetting(
                                title = stringResource(R.string.feeds_preload_ai_overview),
                                description = stringResource(R.string.feeds_preload_ai_overview_description),
                                checked = feed.preloadAiOverview,
                                enabled = !uiState.isBusy,
                                onCheckedChange = { enabled ->
                                    viewModel.setAiOverviewPreloading(feed.id, enabled)
                                }
                            )
                            FeedDivider()
                            FeedSwitchSetting(
                                title = stringResource(R.string.feeds_preload_ai_article_summary),
                                description = stringResource(R.string.feeds_preload_ai_article_summary_description),
                                checked = feed.preloadAiArticleSummary,
                                enabled = !uiState.isBusy,
                                onCheckedChange = { enabled ->
                                    viewModel.setAiArticleSummaryPreloading(feed.id, enabled)
                                }
                            )
                            Text(
                                text = stringResource(R.string.feeds_preload_ai_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
                SettingsCard {
                    Column {
                        FeedSwitchSetting(
                            title = stringResource(R.string.feeds_auto_mark_read),
                            description = stringResource(R.string.feeds_auto_mark_read_description),
                            checked = feed.autoMarkRead,
                            enabled = !uiState.isBusy,
                            onCheckedChange = { enabled ->
                                viewModel.setAutoMarkRead(feed.id, enabled)
                            }
                        )
                    }
                }
            } else {
                Text(text = stringResource(R.string.feeds_not_found), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun FeedSwitchSetting(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(16.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null
        )
    }
}

@Composable
private fun FeedAddress(label: String, value: String?, onCopy: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value?.takeIf(String::isNotBlank) ?: stringResource(R.string.label_not_available),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp)
        )
        if (!value.isNullOrBlank()) {
            Row(modifier = Modifier.offset(x = (-12).dp)) {
                TextButton(onClick = onCopy) {
                    Text(stringResource(R.string.action_copy_url))
                }
                TextButton(onClick = { openChromeCustomTab(context, cleanUrl(value)) }) {
                    Text(stringResource(R.string.action_open_url))
                }
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun FeedDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    )
}

private fun copyUrl(context: Context, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.action_copy_url), value))
}
