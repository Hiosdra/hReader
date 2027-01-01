package com.hiosdra.hreader.presentation.feeds

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiosdra.hreader.core.domain.model.Feed
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.components.AnimatedCount
import com.hiosdra.hreader.presentation.components.FeedIcon
import androidx.compose.ui.res.painterResource
import com.hiosdra.hreader.presentation.text.resolve
import com.hiosdra.hreader.presentation.text.UiText
import com.hiosdra.hreader.core.application.port.out.NetworkStatus
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import com.hiosdra.hreader.core.domain.service.displayUrl
import com.hiosdra.hreader.presentation.theme.Motion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.text.Charsets.UTF_8

private const val OPML_MIME_TYPE = "text/x-opml"
private const val MAX_OPML_BYTES = 100L * 1024L * 1024L

@Composable
fun SubscriptionsPanel(
    selectedFeedId: Long?,
    visible: Boolean,
    onSelectFeed: (Long?) -> Unit,
    onFeedDetails: (Long) -> Unit,
    onAddFeed: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FeedsViewModel,
    networkStatus: NetworkStatus
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by networkStatus.isOnline.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val opmlTitle = stringResource(R.string.feeds_opml_title)
    val opmlFilename = stringResource(R.string.feeds_opml_filename)

    var feedPendingRename by remember { mutableStateOf<Feed?>(null) }
    var feedPendingDeletion by remember { mutableStateOf<Feed?>(null) }
    var offlineMessageDismissed by remember { mutableStateOf(false) }

    LaunchedEffect(visible, isOnline) {
        if (!visible || isOnline) offlineMessageDismissed = false
    }

    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(visible) {
        viewModel.setDrawerVisible(visible)
        if (visible) {
            titleFocus.requestFocus()
            viewModel.reload()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val xml = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    context.contentResolver.openInputStream(uri)?.use { it.readBoundedText(MAX_OPML_BYTES) }
                }.getOrNull()
            }
            if (xml == null) viewModel.reportUnreadableFile() else viewModel.importOpml(xml)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(OPML_MIME_TYPE)
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch { viewModel.exportOpmlTo(opmlTitle) { opml -> writeTo(context, uri, opml) } }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 8.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                stringResource(R.string.feeds_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.focusRequester(titleFocus).focusable()
            )
            if (!uiState.isDemo) Row {
                IconButton(onClick = onAddFeed, enabled = isOnline) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.feeds_add_subscription))
                }
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.feeds_import_opml)) },
                            enabled = isOnline,
                            onClick = {
                                menuOpen = false
                                importLauncher.launch(arrayOf("*/*"))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.feeds_export_opml)) },
                            onClick = {
                                menuOpen = false
                                exportLauncher.launch(opmlFilename)
                            }
                        )
                    }
                }
            }
        }
        if (uiState.isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        uiState.message?.let { message ->
            FeedActionFeedback(
                message = message,
                isError = uiState.messageIsError,
                canRetry = uiState.messageCanRetry,
                onRetry = viewModel::retryLastAction,
                onDismiss = viewModel::dismissMessage
            )
        }
        if (!uiState.isDemo && !isOnline && !offlineMessageDismissed) {
            FeedActionFeedback(
                message = UiText.Resource(R.string.feeds_offline_changes),
                isError = true,
                canRetry = false,
                onRetry = {},
                onDismiss = { offlineMessageDismissed = true }
            )
        }
        when {
            uiState.isLoading && uiState.feeds.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            uiState.isDemo && uiState.feeds.isEmpty() -> {
                Text(stringResource(R.string.demo_description), modifier = Modifier.padding(24.dp))
            }
            uiState.error != null && uiState.feeds.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Text(text = uiState.error?.resolve().orEmpty(), color = MaterialTheme.colorScheme.error)
                        Button(onClick = { viewModel.reload() }, modifier = Modifier.padding(top = 16.dp)) {
                            Text(stringResource(R.string.action_retry))
                        }
                        OutlinedButton(onClick = onAddFeed, enabled = isOnline, modifier = Modifier.padding(top = 8.dp)) {
                            Text(stringResource(R.string.feeds_add_subscription))
                        }
                    }
                }
            }
            uiState.feeds.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.feeds_no_subscriptions), style = MaterialTheme.typography.titleMedium)
                        Button(onClick = onAddFeed, enabled = isOnline, modifier = Modifier.padding(top = 16.dp)) {
                            Text(stringResource(R.string.feeds_subscribe_first))
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                            enabled = isOnline,
                            modifier = Modifier.padding(top = 8.dp)
                        ) { Text(stringResource(R.string.feeds_import_opml)) }
                    }
                }
            }
            else -> {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = { viewModel.updateSearchQuery(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text(stringResource(R.string.feeds_search_subscriptions)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.feeds_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge
                )
                LazyColumn(modifier = Modifier.weight(1f)) {
                    item {
                        PanelRow(
                            icon = {
                                Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        painterResource(R.drawable.ic_subject_24),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            title = stringResource(R.string.main_all_articles),
                            unreadCount = uiState.unreadCounts.values.sum(),
                            selected = selectedFeedId == null,
                            onClick = { onSelectFeed(null) },
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    if (uiState.filteredFeeds.isEmpty()) {
                        item {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp)
                            ) {
                                Text(
                                    stringResource(R.string.feeds_no_matches, uiState.searchQuery),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                OutlinedButton(
                                    onClick = { viewModel.updateSearchQuery("") },
                                    modifier = Modifier.padding(top = 12.dp)
                                ) { Text(stringResource(R.string.feeds_clear_search)) }
                            }
                        }
                    }
                    items(uiState.filteredFeeds, key = { it.id }) { feed ->
                        PanelRow(
                            icon = { FeedIcon(feed.id, feed.title, size = 32.dp) },
                            title = feed.title,
                            subtitle = feed.siteUrl.takeUnless { uiState.isDemo },
                            unreadCount = uiState.unreadCounts[feed.id] ?: 0,
                            selected = feed.id == selectedFeedId,
                            onClick = { onSelectFeed(feed.id) },
                            onDetailsClick = { onFeedDetails(feed.id) },
                            onRename = { feedPendingRename = feed },
                            onUnsubscribe = { feedPendingDeletion = feed },
                            modifier = Modifier.animateItem(
                                fadeInSpec = Motion.standard(),
                                placementSpec = Motion.enter(),
                                fadeOutSpec = Motion.exit()
                            )
                        )
                    }
                }
            }
        }
    }

    feedPendingDeletion?.let { feed ->
        AlertDialog(
            onDismissRequest = { feedPendingDeletion = null },
            title = { Text(stringResource(R.string.feeds_unsubscribe_title, feed.title)) },
            text = { Text(stringResource(R.string.feeds_unsubscribe_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteFeed(feed.id)
                    feedPendingDeletion = null
                }) { Text(stringResource(R.string.action_unsubscribe)) }
            },
            dismissButton = {
                TextButton(onClick = { feedPendingDeletion = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    feedPendingRename?.let { feed ->
        RenameFeedDialog(
            feed = feed,
            onConfirm = { title ->
                viewModel.renameFeed(feed.id, title)
                feedPendingRename = null
            },
            onDismiss = { feedPendingRename = null }
        )
    }
}

@Composable
private fun RenameFeedDialog(feed: Feed, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var title by remember(feed.id) { mutableStateOf(feed.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feeds_rename_title)) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                label = { Text(stringResource(R.string.feeds_name)) }
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(title) }, enabled = title.isNotBlank()) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

private suspend fun writeTo(context: android.content.Context, uri: Uri, opml: String): Boolean =
    withContext(Dispatchers.IO) {
        runCatchingCancellable {
            context.contentResolver.openOutputStream(uri)?.use { output ->
                writeOpml(output, opml)
            } ?: false
        }.getOrDefault(false)
    }

internal fun writeOpml(output: OutputStream?, opml: String): Boolean {
    if (output == null) return false
    return runCatching {
        output.write(opml.toByteArray(UTF_8))
    }.isSuccess
}

private fun java.io.InputStream.readBoundedText(maxBytes: Long): String {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        total += count
        if (total > maxBytes) throw IOException("OPML file exceeds the ${maxBytes}-byte limit")
        output.write(buffer, 0, count)
    }
    return output.toByteArray().toString(UTF_8)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PanelRow(
    icon: @Composable () -> Unit,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    unreadCount: Int = 0,
    onDetailsClick: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onUnsubscribe: (() -> Unit)? = null
) {
    var menuOpen by remember { mutableStateOf(false) }
    val actionsLabel = stringResource(R.string.feeds_actions)
    val containerColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = Motion.standard(),
        label = "subscription container"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(containerColor)
            .combinedClickable(
                role = Role.Button,
                onLongClickLabel = actionsLabel,
                onLongClick = { menuOpen = true }.takeIf { onRename != null || onUnsubscribe != null },
                onClick = onClick
            )
            .semantics { this.selected = selected }
            .heightIn(min = 56.dp)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            subtitle?.let {
                Text(
                    text = displayUrl(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        AnimatedVisibility(visible = unreadCount > 0, enter = Motion.surfaceIn(), exit = Motion.surfaceOut()) {
            AnimatedCount(
                count = unreadCount,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        Box(modifier = Modifier.size(48.dp)) {
            if (onDetailsClick != null || onRename != null || onUnsubscribe != null) {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.feeds_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                onDetailsClick?.let { details ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.feeds_details)) },
                        leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            details()
                        }
                    )
                }
                onRename?.let { rename ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_rename)) },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            rename()
                        }
                    )
                }
                onUnsubscribe?.let { unsubscribe ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_unsubscribe)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            unsubscribe()
                        }
                    )
                }
            }
        }
    }
}
