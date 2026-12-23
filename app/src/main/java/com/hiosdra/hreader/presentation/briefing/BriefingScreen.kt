package com.hiosdra.hreader.presentation.briefing

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.briefing.BriefArticle
import com.hiosdra.hreader.core.application.briefing.Pick
import com.hiosdra.hreader.core.application.briefing.Reason
import com.hiosdra.hreader.core.application.briefing.Response
import com.hiosdra.hreader.core.application.usecase.briefing.Playback
import com.hiosdra.hreader.presentation.components.ArticleListSkeleton
import com.hiosdra.hreader.presentation.components.CompletionMark
import com.hiosdra.hreader.presentation.theme.HReaderSpacing
import com.hiosdra.hreader.presentation.theme.Motion

private typealias ArticleImage = @Composable (BriefArticle, String, Modifier) -> Unit

private enum class BriefPhase { LOADING, FAILED, READY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BriefingScreen(
    viewModel: BriefingViewModel,
    onBack: () -> Unit,
    image: @Composable (BriefArticle, String, Modifier) -> Unit,
    onOpen: (Long) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val title = stringResource(R.string.brief_title)
    val edition = state.edition
    var showPromotions by rememberSaveable { mutableStateOf(false) }
    var showSaved by rememberSaveable { mutableStateOf(false) }
    var expandedPicks by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val open: (Long) -> Unit = {
        viewModel.opened(it)
        onOpen(it)
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(title, style = MaterialTheme.typography.titleLarge) },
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
        val phase = when {
            edition != null -> BriefPhase.READY
            state.failed -> BriefPhase.FAILED
            else -> BriefPhase.LOADING
        }
        AnimatedContent(
            targetState = phase,
            transitionSpec = { Motion.contentFade() },
            modifier = Modifier.fillMaxSize().padding(padding),
            label = "briefing phase"
        ) { shownPhase ->
            when (shownPhase) {
                BriefPhase.FAILED -> LoadFailure(Modifier, viewModel::reload)
                BriefPhase.LOADING -> ArticleListSkeleton()
                BriefPhase.READY -> if (edition != null) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = HReaderSpacing.space8)
                    ) {
                        item("tools") {
                            BriefTools(state, playback, { viewModel.play(title) }, viewModel::pause, viewModel::stop, viewModel::write,
                                viewModel::previousStory, viewModel::nextStory)
                        }
                        if (edition.saved.isNotEmpty()) {
                            section(
                                "later", R.string.brief_later, edition.saved, showSaved, { showSaved = !showSaved }
                            ) { article ->
                                SourceRow(article, open) {
                                    SaveButton(saved = true) { viewModel.save(article) }
                                }
                            }
                        }
                        if (edition.picks.isEmpty()) {
                            item("empty") { EmptyBriefing() }
                        }
                        edition.picks.forEachIndexed { index, pick ->
                            val response = state.responses[pick.lead.id]
                            val hidden = response == Response.LESS || response == Response.KNOWN
                            item(pick.lead.id) {
                                Column(Modifier.animateItem(Motion.standard(), Motion.enter(), Motion.exit())) {
                                    if (index > 0) {
                                        HorizontalDivider(
                                            Modifier.padding(horizontal = HReaderSpacing.space4),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                        )
                                    }
                                    if (hidden) {
                                        HiddenPick { viewModel.respond(pick, Response.RESET) }
                                    } else {
                                        PickItem(
                                            pick, featured = index == 0, state.summary(pick), pick.lead.id in state.summaries,
                                            edition.saved.any { it.key == pick.lead.key }, edition.personalized, response, image,
                                            open, { viewModel.save(pick.lead) }, { viewModel.respond(pick, it) },
                                            { expandedPicks = expandedPicks.toggled(pick.lead.id) }
                                        )
                                    }
                                }
                            }
                            if (!hidden && pick.lead.id in expandedPicks) {
                                items(pick.sources, key = { "source-${pick.lead.id}-${it.id}" }) { source ->
                                    Box(Modifier.animateItem(Motion.standard(), Motion.enter(), Motion.exit()).padding(horizontal = HReaderSpacing.space4)) { SourceRow(source, open) }
                                }
                            }
                        }
                        if (edition.promotions.isNotEmpty()) {
                            section(
                                "promotions", R.string.brief_promotions, edition.promotions,
                                showPromotions, { showPromotions = !showPromotions },
                                footer = { ReadAction(state, ReadGroup.PROMOTIONS, viewModel::markRead, viewModel::restoreUnread) }
                            ) { SourceRow(it, open) }
                        }
                        item("finish") {
                            FinishSection(state, viewModel::markRead, viewModel::restoreUnread) {
                                viewModel.finish()
                                onBack()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadFailure(modifier: Modifier, retry: () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(HReaderSpacing.space8),
        verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space4, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(R.string.brief_failed), textAlign = TextAlign.Center)
        FilledTonalButton(onClick = retry) { Text(stringResource(R.string.action_retry)) }
    }
}

@Composable
private fun EmptyBriefing() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = HReaderSpacing.space8, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space4),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CompletionMark()
        Text(
            stringResource(R.string.brief_empty), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HiddenPick(undo: () -> Unit) {
    Row(
        Modifier.padding(start = HReaderSpacing.space4, end = HReaderSpacing.space2),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.brief_hidden), Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = undo) { Text(stringResource(R.string.action_undo)) }
    }
}

private fun List<Long>.toggled(id: Long) = if (id in this) this - id else this + id

private fun LazyListScope.section(
    key: String,
    @StringRes title: Int,
    articles: List<BriefArticle>,
    expanded: Boolean,
    toggle: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    row: @Composable (BriefArticle) -> Unit
) {
    item(key) {
        SectionPart(first = true, last = !expanded && footer == null, modifier = sectionMotion()) {
            SectionHeader(stringResource(title), articles.size, expanded, toggle)
        }
    }
    if (expanded) {
        itemsIndexed(articles, key = { _, article -> "$key-${article.id}" }) { index, article ->
            SectionPart(
                first = false,
                last = footer == null && index == articles.lastIndex,
                modifier = sectionMotion()
            ) {
                Box(Modifier.padding(horizontal = HReaderSpacing.space4)) { row(article) }
            }
        }
    }
    if (footer != null) {
        item("$key-footer") { SectionPart(first = false, last = true, modifier = sectionMotion()) { footer() } }
    }
}

private fun LazyItemScope.sectionMotion(): Modifier =
    Modifier.animateItem(Motion.standard(), Motion.enter(), Motion.exit())

@Composable
private fun SectionPart(first: Boolean, last: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val square = CornerSize(0.dp)
    val rounded = MaterialTheme.shapes.large
    Surface(
        modifier = modifier.fillMaxWidth().padding(
            start = HReaderSpacing.space4,
            top = if (first) HReaderSpacing.space3 else 0.dp,
            end = HReaderSpacing.space4,
            bottom = if (last) HReaderSpacing.space3 else 0.dp
        ),
        shape = rounded.copy(
            topStart = if (first) rounded.topStart else square,
            topEnd = if (first) rounded.topEnd else square,
            bottomStart = if (last) rounded.bottomStart else square,
            bottomEnd = if (last) rounded.bottomEnd else square
        ),
        color = MaterialTheme.colorScheme.surfaceContainer,
        content = content
    )
}

@Composable
private fun SectionHeader(title: String, count: Int, expanded: Boolean, toggle: () -> Unit) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.standard(),
        label = "section chevron"
    )
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle).heightIn(min = 56.dp)
            .padding(horizontal = HReaderSpacing.space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space3)
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(
            count.toString(), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Icon(
            Icons.Filled.KeyboardArrowDown, contentDescription = null,
            modifier = Modifier.rotate(chevronRotation), tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReadAction(state: BriefState, group: ReadGroup, mark: (ReadGroup) -> Unit, restore: (ReadGroup) -> Unit) {
    val marked = state.markedRead[group]
    if (marked != null) {
        MarkedRead(marked.size, Modifier.padding(start = HReaderSpacing.space4, end = HReaderSpacing.space2)) {
            restore(group)
        }
        return
    }
    TextButton(onClick = { mark(group) }, modifier = Modifier.padding(horizontal = HReaderSpacing.space1)) {
        Text(stringResource(R.string.brief_mark_read, state.articles(group).size))
    }
}

@Composable
private fun MarkedRead(count: Int, modifier: Modifier, restore: () -> Unit) {
    Row(
        modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)
    ) {
        Icon(
            Icons.Filled.Check, contentDescription = null,
            modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary
        )
        Text(
            stringResource(R.string.brief_marked_read, count), Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        if (count > 0) TextButton(onClick = restore) { Text(stringResource(R.string.action_undo)) }
    }
}

@Composable
private fun FinishSection(
    state: BriefState,
    mark: (ReadGroup) -> Unit,
    restore: (ReadGroup) -> Unit,
    finish: () -> Unit
) {
    val marked = state.markedRead[ReadGroup.PICKS]
    val count = state.articles(ReadGroup.PICKS).size
    Column(
        Modifier.fillMaxWidth().padding(horizontal = HReaderSpacing.space4, vertical = HReaderSpacing.space4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)
    ) {
        if (marked != null) {
            MarkedRead(marked.size, Modifier.fillMaxWidth()) { restore(ReadGroup.PICKS) }
            Button(onClick = finish, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.brief_done)) }
            return@Column
        }
        if (count > 0) {
            Button(onClick = { mark(ReadGroup.PICKS) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.brief_mark_read, count))
            }
        }
        TextButton(onClick = finish) {
            Text(stringResource(if (count > 0) R.string.brief_finish else R.string.brief_done))
        }
        if (state.edition?.personalized == true && state.visible.isNotEmpty()) {
            Text(
                stringResource(R.string.brief_finish_hint), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    write: () -> Unit,
    previous: () -> Unit,
    next: () -> Unit
) {
    val edition = state.edition ?: return
    val picks = state.visible
    Column(
        Modifier.padding(horizontal = HReaderSpacing.space4).padding(bottom = HReaderSpacing.space4),
        verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)
    ) {
        Text(
            stringResource(R.string.brief_count, picks.size), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!edition.personalized) Text(stringResource(R.string.brief_history), style = MaterialTheme.typography.bodySmall)
        val story = playback.story?.takeIf { playback.active }
        story?.let(state.spoken::getOrNull)?.let {
            Text("${story + 1}/${state.spoken.size} · $it", style = MaterialTheme.typography.titleSmall)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)) {
            if (playback.active) {
                IconButton(onClick = previous, enabled = story != null) {
                    Icon(painterResource(R.drawable.ic_skip_previous_24), stringResource(R.string.brief_previous_story))
                }
                FilledTonalButton(onClick = pause) {
                    Text(stringResource(if (playback.paused) R.string.tts_resume else R.string.tts_pause))
                }
                IconButton(onClick = next, enabled = (story ?: -1) < state.spoken.lastIndex) {
                    Icon(painterResource(R.drawable.ic_skip_next_24), stringResource(R.string.brief_next_story))
                }
                TextButton(onClick = stop) { Text(stringResource(R.string.tts_stop)) }
            } else if (picks.isNotEmpty()) {
                FilledTonalButton(onClick = play, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.brief_listen))
                }
            }
            if (edition.canSummarize && !state.writing && picks.any { it.lead.id !in state.summaries }) {
                OutlinedButton(onClick = write, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                    Icon(painterResource(R.drawable.ic_auto_awesome_24), contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.brief_write))
                }
            }
        }
        if (state.writing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.incomplete) Text(stringResource(R.string.brief_fallback), style = MaterialTheme.typography.bodySmall)
        (playback.error ?: state.audioError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun PickItem(
    pick: Pick,
    featured: Boolean,
    summary: String,
    generated: Boolean,
    saved: Boolean,
    personalized: Boolean,
    response: Response?,
    image: ArticleImage,
    open: (Long) -> Unit,
    save: () -> Unit,
    respond: (Response) -> Unit,
    toggleSources: () -> Unit
) {
    val lead = pick.lead
    Column(
        Modifier.fillMaxWidth().clickable { open(lead.id) }
            .padding(horizontal = HReaderSpacing.space4).padding(top = HReaderSpacing.space4),
        verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)
    ) {
        if (featured && lead.imageUrl != null) {
            image(
                lead, lead.imageUrl,
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.large)
            )
            Spacer(Modifier.height(HReaderSpacing.space1))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space4)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space1)) {
                Text(
                    stringResource(pick.reason.label()), color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    lead.title, fontWeight = FontWeight.SemiBold,
                    style = if (featured) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium
                )
                Text(
                    lead.metadata(), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!featured && lead.imageUrl != null) {
                image(lead, lead.imageUrl, Modifier.size(80.dp).clip(MaterialTheme.shapes.medium))
            }
        }
        pick.previous?.let {
            Text(
                stringResource(R.string.brief_previous, it), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (generated) {
            Text(
                stringResource(R.string.brief_ai), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (summary.isNotBlank()) {
            Text(
                if (generated) summary else summary.substringBefore('\n'),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (generated) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (pick.sources.size > 1) {
                TextButton(
                    onClick = toggleSources,
                    contentPadding = PaddingValues(end = HReaderSpacing.space3)
                ) {
                    Text(stringResource(R.string.brief_sources, pick.sources.size))
                }
            }
            Spacer(Modifier.weight(1f))
            SaveButton(saved, save)
            if (personalized) FeedbackMenu(response, respond)
        }
    }
}

@Composable
private fun BriefArticle.metadata(): String {
    val age = DateUtils.getRelativeTimeSpanString(
        published.toEpochMilli(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE
    ).toString()
    val time = minutes?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.article_reading_time_minutes, it, it) }
    return listOfNotNull(source, age, time).joinToString(" · ")
}

@Composable
private fun SaveButton(saved: Boolean, save: () -> Unit) {
    IconButton(onClick = save) {
        AnimatedContent(saved, transitionSpec = { Motion.iconSwap() }, label = "bookmark") { kept ->
            Icon(
                painterResource(if (kept) R.drawable.ic_bookmark_24 else R.drawable.ic_bookmark_border_24),
                stringResource(if (kept) R.string.brief_remove else R.string.brief_save),
                tint = if (kept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FeedbackMenu(response: Response?, respond: (Response) -> Unit) {
    var shown by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { shown = true }) {
            Icon(
                Icons.Filled.MoreVert, stringResource(R.string.action_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
private fun SourceRow(article: BriefArticle, open: (Long) -> Unit, action: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().clickable { open(article.id) }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(vertical = HReaderSpacing.space2)) {
            Text(article.title, style = MaterialTheme.typography.bodyMedium)
            Text(
                article.source, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        action()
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
