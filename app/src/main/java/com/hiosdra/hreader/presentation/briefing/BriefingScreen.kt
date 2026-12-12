package com.hiosdra.hreader.presentation.briefing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.briefing.BriefArticle
import com.hiosdra.hreader.core.application.briefing.Pick
import com.hiosdra.hreader.core.application.briefing.Reason
import com.hiosdra.hreader.core.application.briefing.Response
import com.hiosdra.hreader.core.application.usecase.briefing.Playback

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BriefingScreen(viewModel: BriefingViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val title = stringResource(R.string.brief_title)
    val edition = state.edition
    var showSaved by rememberSaveable { mutableStateOf(false) }
    val open: (Long) -> Unit = {
        viewModel.opened(it)
        onOpen(it)
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(title) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                }
            },
            actions = {
                IconButton(onClick = viewModel::reload, enabled = edition != null) {
                    Icon(Icons.Filled.Refresh, stringResource(R.string.action_refresh))
                }
            }
        )
    }) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (edition == null) {
                item {
                    if (state.failed) {
                        Text(stringResource(R.string.brief_failed))
                        TextButton(onClick = viewModel::reload) { Text(stringResource(R.string.action_retry)) }
                    } else CircularProgressIndicator()
                }
                return@LazyColumn
            }
            item("tools") {
                BriefTools(state, playback, { viewModel.play(title) }, viewModel::pause, viewModel::stop, viewModel::write)
            }
            if (edition.saved.isNotEmpty()) {
                item("later") {
                    TextButton(onClick = { showSaved = !showSaved }) {
                        Text(stringResource(R.string.brief_later) + " · " + edition.saved.size)
                    }
                }
                if (showSaved) {
                    items(edition.saved, key = { "saved-${it.id}" }) { article ->
                        SourceRow(article, open)
                        TextButton(onClick = { viewModel.save(article) }) {
                            Text(stringResource(R.string.brief_remove))
                        }
                    }
                }
            }
            if (edition.picks.isEmpty()) {
                item { Text(stringResource(R.string.brief_empty)) }
            }
            items(edition.picks, key = { it.lead.id }) { pick ->
                val response = state.responses[pick.lead.id]
                if (response == Response.LESS || response == Response.KNOWN) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.brief_hidden), Modifier.weight(1f))
                        TextButton(onClick = { viewModel.respond(pick, Response.RESET) }) {
                            Text(stringResource(R.string.action_undo))
                        }
                    }
                } else {
                    PickCard(
                        pick, state.summary(pick), pick.lead.id in state.summaries,
                        edition.saved.any { it.key == pick.lead.key }, edition.personalized, response,
                        open, { viewModel.save(pick.lead) }, { viewModel.respond(pick, it) }
                    )
                }
            }
            item {
                if (edition.personalized && state.visible.isNotEmpty()) {
                    Text(
                        stringResource(R.string.brief_finish_hint),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                FilledTonalButton(
                    onClick = {
                        viewModel.finish()
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.brief_finish))
                }
            }
        }
    }
}

@Composable
private fun BriefTools(
    state: BriefState,
    playback: Playback,
    play: () -> Unit,
    pause: () -> Unit,
    stop: () -> Unit,
    write: () -> Unit
) {
    val edition = state.edition ?: return
    val picks = state.visible
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.brief_count, picks.size), style = MaterialTheme.typography.titleMedium)
        if (!edition.personalized) Text(stringResource(R.string.brief_history), style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (playback.active) {
                Button(onClick = pause) {
                    Text(stringResource(if (playback.paused) R.string.tts_resume else R.string.tts_pause))
                }
                TextButton(onClick = stop) { Text(stringResource(R.string.tts_stop)) }
            } else if (picks.isNotEmpty()) {
                Button(onClick = play) { Text(stringResource(R.string.brief_listen)) }
            }
            if (edition.canSummarize && !state.writing && picks.any { it.lead.id !in state.summaries }) {
                TextButton(onClick = write) { Text(stringResource(R.string.brief_write)) }
            }
        }
        if (state.writing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.incomplete) Text(stringResource(R.string.brief_fallback))
        (playback.error ?: state.audioError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun PickCard(
    pick: Pick,
    summary: String,
    generated: Boolean,
    saved: Boolean,
    personalized: Boolean,
    response: Response?,
    open: (Long) -> Unit,
    save: () -> Unit,
    respond: (Response) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val lead = pick.lead
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(pick.reason.label()), Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge
                )
                if (personalized) FeedbackMenu(response, respond)
            }
            pick.previous?.let {
                Text(stringResource(R.string.brief_previous, it), style = MaterialTheme.typography.bodySmall)
            }
            Column(Modifier.fillMaxWidth().clickable { open(lead.id) }.heightIn(min = 48.dp)) {
                Text(lead.title, style = MaterialTheme.typography.titleMedium)
                val time = lead.minutes?.takeIf { it > 0 }?.let {
                    pluralStringResource(R.plurals.article_reading_time_minutes, it, it)
                }
                Text(listOfNotNull(lead.source, time).joinToString(" · "), style = MaterialTheme.typography.labelMedium)
            }
            if (generated) Text(stringResource(R.string.brief_ai), style = MaterialTheme.typography.labelSmall)
            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodyMedium)
            FlowRow {
                TextButton(onClick = save) {
                    Text(stringResource(if (saved) R.string.brief_remove else R.string.brief_save))
                }
                if (pick.sources.size > 1) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(stringResource(R.string.brief_sources, pick.sources.size))
                    }
                }
            }
            if (expanded) pick.sources.forEach { SourceRow(it, open) }
        }
    }
}

@Composable
private fun FeedbackMenu(response: Response?, respond: (Response) -> Unit) {
    var shown by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { shown = true }) {
            Icon(Icons.Filled.MoreVert, stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = shown, onDismissRequest = { shown = false }) {
            val more = response == Response.MORE
            listOf(
                if (more) Response.RESET to R.string.action_undo else Response.MORE to R.string.brief_more,
                Response.LESS to R.string.brief_less,
                Response.KNOWN to R.string.brief_known
            ).forEach { (action, label) ->
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                    shown = false
                    respond(action)
                })
            }
        }
    }
}

@Composable
private fun SourceRow(article: BriefArticle, open: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { open(article.id) }.heightIn(min = 48.dp).padding(vertical = 8.dp)) {
        Text(article.source, style = MaterialTheme.typography.labelMedium)
        Text(article.title, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun Reason.label() = when (this) {
    Reason.UPDATE -> R.string.brief_update
    Reason.INTEREST -> R.string.brief_interest
    Reason.COVERAGE -> R.string.brief_coverage
    Reason.FAMILIAR -> R.string.brief_familiar
    Reason.FRESH -> R.string.brief_fresh
    Reason.DISCOVERY -> R.string.brief_discovery
}
