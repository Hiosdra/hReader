package com.hiosdra.hreader.presentation.triage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.triage.NoiseReason
import com.hiosdra.hreader.core.application.triage.TriageItem
import com.hiosdra.hreader.presentation.theme.sectionCardColors
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TriageScreen(
    viewModel: TriageViewModel,
    onBack: () -> Unit,
    onOpenArticle: (Long) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    UndoSnackbar(state.undo, snackbarHostState, onUndo = viewModel::undo, onDismiss = viewModel::dismissUndo)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = state.feedTitle,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.triage_title),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::classify, enabled = !state.classifying) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.triage_classify))
                    }
                }
            )
        },
        bottomBar = {
            val targets = state.noiseTargets.size
            if (targets > 0) {
                Surface(tonalElevation = 3.dp) {
                    Button(
                        onClick = viewModel::markNoiseRead,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(pluralStringResource(R.plurals.triage_mark_noise_read, targets, targets))
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.classifying) item(key = "classifying") { ClassifyingBanner() }
            state.message?.let { message ->
                item(key = "message") { MessageCard(message, onDismiss = viewModel::dismissMessage) }
            }
            val empty = state.interest.isEmpty() && state.valuable.isEmpty() &&
                state.unsorted.isEmpty() && state.noise.isEmpty()
            if (state.loaded && empty) {
                item(key = "empty") { HintText(stringResource(R.string.triage_empty)) }
            }
            section(
                key = "interest",
                title = R.string.triage_section_interest,
                hint = R.string.triage_section_interest_hint,
                items = state.interest,
                onOpen = onOpenArticle
            )
            section(key = "valuable", title = R.string.triage_section_valuable, items = state.valuable, onOpen = onOpenArticle)
            section(key = "unsorted", title = R.string.triage_section_unsorted, items = state.unsorted, onOpen = onOpenArticle)
            section(
                key = "noise",
                title = R.string.triage_section_noise,
                hint = R.string.triage_section_noise_hint,
                items = state.noise,
                onOpen = onOpenArticle,
                kept = state.kept,
                onToggleKeep = viewModel::toggleKeep
            )
        }
    }
}

private fun LazyListScope.section(
    key: String,
    title: Int,
    items: List<TriageItem>,
    onOpen: (Long) -> Unit,
    hint: Int? = null,
    kept: Set<Long>? = null,
    onToggleKeep: (Long) -> Unit = {}
) {
    if (items.isEmpty()) return
    item(key = "$key-header") {
        Column(modifier = Modifier.padding(top = 8.dp)) {
            Text(
                text = "${stringResource(title)} · ${items.size}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            hint?.let { HintText(stringResource(it)) }
        }
    }
    item(key = "$key-items") {
        Card(modifier = Modifier.fillMaxWidth(), colors = sectionCardColors()) {
            items.forEachIndexed { index, article ->
                if (index > 0) HorizontalDivider()
                TriageRow(
                    item = article,
                    kept = kept?.contains(article.entryId),
                    onOpen = { onOpen(article.entryId) },
                    onToggleKeep = { onToggleKeep(article.entryId) }
                )
            }
        }
    }
}

@Composable
private fun TriageRow(
    item: TriageItem,
    kept: Boolean?,
    onOpen: () -> Unit,
    onToggleKeep: () -> Unit
) {
    val locale = LocalLocale.current.platformLocale
    val formatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).withZone(ZoneId.systemDefault())
    }
    val reason = item.noiseReason?.let { stringResource(it.labelRes()) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = if (kept == null) 16.dp else 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(formatter.format(item.publishedAt), reason).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (kept != null) {
            IconButton(onClick = onToggleKeep) {
                Icon(
                    imageVector = if (kept) Icons.Filled.Star else Icons.Outlined.Star,
                    contentDescription = stringResource(R.string.triage_keep),
                    tint = if (kept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ClassifyingBanner() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        HintText(stringResource(R.string.triage_classifying))
    }
}

@Composable
private fun MessageCard(message: TriageMessage, onDismiss: () -> Unit) {
    val text = when (message) {
        TriageMessage.ModelMissing -> stringResource(R.string.triage_model_missing)
        is TriageMessage.Failed -> stringResource(R.string.triage_failed, message.detail.orEmpty())
    }
    Card(modifier = Modifier.fillMaxWidth(), colors = sectionCardColors()) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp)) {
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.action_dismiss))
            }
        }
    }
}

@Composable
private fun HintText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun UndoSnackbar(
    undo: TriageUndo?,
    hostState: SnackbarHostState,
    onUndo: () -> Unit,
    onDismiss: (Long) -> Unit
) {
    val message = undo?.let { pluralStringResource(R.plurals.triage_marked_read, it.entryIds.size, it.entryIds.size) }
    val action = stringResource(R.string.action_undo)
    LaunchedEffect(undo?.id) {
        if (undo == null || message == null) return@LaunchedEffect
        val result = hostState.showSnackbar(message, actionLabel = action, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) onUndo() else onDismiss(undo.id)
    }
}

private fun NoiseReason.labelRes(): Int = when (this) {
    NoiseReason.MUTE_RULE -> R.string.triage_reason_mute_rule
    NoiseReason.STORY_ALREADY_READ -> R.string.triage_reason_story_read
    NoiseReason.IGNORED_IN_LIST -> R.string.triage_reason_ignored
    NoiseReason.MODEL -> R.string.triage_reason_model
}
