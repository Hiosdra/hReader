package com.hiosdra.hreader.presentation.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.sync.OfflinePreparationProgress
import com.hiosdra.hreader.core.application.sync.OfflinePreparationStage
import com.hiosdra.hreader.presentation.components.CompletionMark
import com.hiosdra.hreader.presentation.components.rememberLastNonNull
import com.hiosdra.hreader.presentation.theme.HReaderSpacing
import com.hiosdra.hreader.presentation.theme.Motion

internal data class EmptyStateModel(
    val error: String? = null,
    val isSyncing: Boolean = false,
    val onRetry: () -> Unit
)

@Composable
internal fun OfflinePreparationProgressBanner(progress: OfflinePreparationProgress) {
    val count = progress.total.takeIf { it > 0 }?.let {
        stringResource(R.string.offline_progress_count, progress.done, it)
    }.orEmpty()
    val label = when (progress.stage) {
        OfflinePreparationStage.SYNCING -> stringResource(R.string.offline_syncing_articles)
        OfflinePreparationStage.DOWNLOADING_CONTENT ->
            stringResource(R.string.offline_downloading_content, count)
        OfflinePreparationStage.ARCHIVING_PAGES ->
            stringResource(R.string.offline_saving_pages, count)
        OfflinePreparationStage.IDLE -> if (progress.isFullOffline) {
            stringResource(R.string.offline_downloading_full_pages)
        } else {
            stringResource(R.string.offline_downloading)
        }
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.size(8.dp))
            if (progress.total > 0) {
                val fraction by animateFloatAsState(
                    targetValue = (progress.done.toFloat() / progress.total).coerceIn(0f, 1f),
                    animationSpec = Motion.standard(),
                    label = "offline progress"
                )
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmptyState(
    modifier: Modifier,
    model: EmptyStateModel,
    hasSearchQuery: Boolean,
    showReadArticles: Boolean,
    readCount: Int,
    feedId: Long?,
    onClearSearch: () -> Unit,
    onBrowseFeeds: () -> Unit,
    onAddFeed: () -> Unit,
    onBack: () -> Unit,
    onShowAllArticles: () -> Unit
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            if (model.isSyncing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 20.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.notification_sync_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            when {
                model.error != null -> {
                    Text(
                        text = model.error,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = model.onRetry, modifier = Modifier.padding(top = 20.dp)) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
                hasSearchQuery -> {
                    Text(
                        text = stringResource(R.string.main_nothing_matches_search),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                    Button(onClick = onClearSearch, modifier = Modifier.padding(top = 20.dp)) {
                        Text(stringResource(R.string.main_clear_search))
                    }
                }
                !showReadArticles && readCount > 0 -> {
                    CompletionMark(Modifier.padding(bottom = HReaderSpacing.space4))
                    Text(
                        text = stringResource(R.string.main_all_caught_up),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.main_all_caught_up_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Button(onClick = onShowAllArticles, modifier = Modifier.padding(top = 20.dp)) {
                        Text(stringResource(R.string.main_show_all_from_empty))
                    }
                    TextButton(onClick = model.onRetry) {
                        Text(stringResource(R.string.main_refresh_now))
                    }
                }
                else -> {
                    Text(
                        text = stringResource(
                            if (feedId == null) R.string.main_no_articles else R.string.main_no_feed_articles
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = { if (feedId == null) onBrowseFeeds() else onBack() },
                        modifier = Modifier.padding(top = 20.dp)
                    ) {
                        Text(
                            stringResource(
                                if (feedId == null) R.string.main_browse_subscriptions
                                else R.string.main_back_to_all_articles
                            )
                        )
                    }
                    FlowRow(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TextButton(onClick = onAddFeed) {
                            Text(stringResource(R.string.main_add_subscription))
                        }
                        TextButton(onClick = model.onRetry) {
                            Text(stringResource(R.string.main_refresh_now))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun InitialSyncState(modifier: Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.main_syncing_first_time),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
internal fun ArticleScopeBar(
    onOpenBriefing: () -> Unit,
    feedId: Long?,
    searchQuery: String,
    showReadArticles: Boolean,
    onShowReadArticles: (Boolean) -> Unit,
    onClearSearch: () -> Unit,
    onLeaveFeed: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = HReaderSpacing.space4, vertical = HReaderSpacing.space1),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LeaveFeedChip(visible = feedId != null, onClick = onLeaveFeed)
            ScopeInputChip(
                label = stringResource(
                    R.string.main_scope_search,
                    rememberLastNonNull(searchQuery.takeIf(String::isNotBlank)).orEmpty()
                ),
                visible = searchQuery.isNotBlank(),
                onRemove = onClearSearch
            )
            ScopeFilterChip(
                label = stringResource(R.string.main_scope_unread),
                selected = !showReadArticles,
                onClick = { onShowReadArticles(false) }
            )
            Spacer(Modifier.width(HReaderSpacing.space2))
            ScopeFilterChip(
                label = stringResource(R.string.main_scope_all),
                selected = showReadArticles,
                onClick = { onShowReadArticles(true) }
            )
            if (searchQuery.isBlank() && feedId == null) {
                Spacer(Modifier.width(HReaderSpacing.space2))
                AssistChip(
                    onClick = onOpenBriefing,
                    label = { Text(stringResource(R.string.brief_title)) },
                    shape = CircleShape
                )
            }
        }
    }
}

@Composable
private fun ScopeFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) }, shape = CircleShape)
}

@Composable
private fun RowScope.LeaveFeedChip(visible: Boolean, onClick: () -> Unit) {
    ScopeVisibility(visible) {
        OutlinedIconButton(
            onClick = onClick,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .padding(end = HReaderSpacing.space2)
                .size(32.dp)
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.main_all_articles),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun RowScope.ScopeVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = expandHorizontally(Motion.standard()) + fadeIn(Motion.standard()),
        exit = shrinkHorizontally(Motion.standard()) + fadeOut(Motion.exit())
    ) {
        content()
    }
}

@Composable
private fun RowScope.ScopeInputChip(label: String, visible: Boolean, onRemove: () -> Unit) {
    ScopeVisibility(visible) {
        InputChip(
            selected = false,
            onClick = onRemove,
            label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp)) },
            shape = CircleShape,
            modifier = Modifier
                .widthIn(max = 220.dp)
                .padding(end = HReaderSpacing.space2)
        )
    }
}

@Composable
internal fun OfflineBanner(onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.main_offline_banner),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 4.dp)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.action_dismiss)
                )
            }
        }
    }
}

@Composable
internal fun AiModelUnavailableBanner(
    modelId: String,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(R.string.main_ai_model_unavailable_title),
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = stringResource(R.string.main_ai_model_unavailable_message, modelId),
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpenSettings) {
                    Text(stringResource(R.string.action_show_settings))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_dismiss))
                }
            }
        }
    }
}
