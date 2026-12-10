package com.hiosdra.hreader.presentation.triage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.triage.InterestProgress
import com.hiosdra.hreader.core.application.triage.NoiseReason
import com.hiosdra.hreader.core.application.triage.TriageItem
import com.hiosdra.hreader.core.application.triage.TriageStats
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
        ) {
            if (state.classifying) item(key = "classifying") { Spaced { ClassifyingBanner() } }
            state.message?.let { message ->
                item(key = "message") { Spaced { MessageCard(message, onDismiss = viewModel::dismissMessage) } }
            }
            val empty = state.interest.isEmpty() && state.valuable.isEmpty() &&
                state.unsorted.isEmpty() && state.noise.isEmpty()
            if (state.loaded && empty) {
                item(key = "empty") { Spaced { HintText(stringResource(R.string.triage_empty)) } }
            }
            state.interestProgress?.takeIf { it.available && !it.ready }?.let { progress ->
                item(key = "interest-progress") { Spaced { InterestProgressCard(progress) } }
            }
            val open: (TriageItem) -> Unit = { item ->
                viewModel.opened(item)
                onOpenArticle(item.entryId)
            }
            section(
                key = "interest",
                title = R.string.triage_section_interest,
                hint = R.string.triage_section_interest_hint,
                items = state.interest,
                onOpen = open
            )
            section(key = "valuable", title = R.string.triage_section_valuable, items = state.valuable, onOpen = open)
            section(key = "unsorted", title = R.string.triage_section_unsorted, items = state.unsorted, onOpen = open)
            section(
                key = "noise",
                title = R.string.triage_section_noise,
                hint = R.string.triage_section_noise_hint,
                items = state.noise,
                onOpen = open,
                onKeep = viewModel::keep
            )
            state.stats?.takeUnless { it.isEmpty }?.let { stats ->
                item(key = "stats") { Spaced { StatsCard(stats) } }
            }
        }
    }
}

private fun LazyListScope.section(
    key: String,
    title: Int,
    items: List<TriageItem>,
    onOpen: (TriageItem) -> Unit,
    hint: Int? = null,
    onKeep: ((TriageItem) -> Unit)? = null
) {
    if (items.isEmpty()) return
    item(key = "$key-header") {
        Column(modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)) {
            Text(
                text = "${stringResource(title)} · ${items.size}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            hint?.let { HintText(stringResource(it)) }
        }
    }
    itemsIndexed(items, key = { _, article -> "$key-${article.entryId}" }) { index, article ->
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = segmentShape(first = index == 0, last = index == items.lastIndex),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column {
                if (index > 0) HorizontalDivider()
                TriageRow(
                    item = article,
                    onOpen = { onOpen(article) },
                    onKeep = onKeep?.let { keep -> { keep(article) } }
                )
            }
        }
    }
}

@Composable
private fun segmentShape(first: Boolean, last: Boolean): Shape {
    val corner = MaterialTheme.shapes.medium
    return when {
        first && last -> corner
        first -> corner.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize)
        last -> corner.copy(topStart = ZeroCornerSize, topEnd = ZeroCornerSize)
        else -> RectangleShape
    }
}

@Composable
private fun Spaced(content: @Composable () -> Unit) {
    Box(modifier = Modifier.padding(top = 12.dp)) { content() }
}

@Composable
private fun TriageRow(
    item: TriageItem,
    onOpen: () -> Unit,
    onKeep: (() -> Unit)?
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
            .padding(start = 16.dp, end = if (onKeep == null) 16.dp else 4.dp, top = 12.dp, bottom = 12.dp),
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
        if (onKeep != null) {
            TextButton(onClick = onKeep) {
                Text(stringResource(R.string.triage_keep))
            }
        }
    }
}

@Composable
private fun InterestProgressCard(progress: InterestProgress) {
    Card(modifier = Modifier.fillMaxWidth(), colors = sectionCardColors()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.triage_interest_progress, progress.signals, progress.required),
                style = MaterialTheme.typography.bodyMedium
            )
            LinearProgressIndicator(
                progress = { (progress.signals.toFloat() / progress.required).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun StatsCard(stats: TriageStats) {
    Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.triage_stats_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        HintText(stringResource(R.string.triage_stats_noise, stats.noiseMarkedRead, stats.noiseReadUndone))
        HintText(stringResource(R.string.triage_stats_kept, stats.keptFromNoise))
        HintText(stringResource(R.string.triage_stats_opened, stats.openedInterest, stats.openedValuable, stats.openedNoise))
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
    val message = when (undo) {
        is TriageUndo.MarkedRead -> pluralStringResource(R.plurals.triage_marked_read, undo.entryIds.size, undo.entryIds.size)
        is TriageUndo.Kept -> stringResource(R.string.triage_kept)
        null -> null
    }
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
