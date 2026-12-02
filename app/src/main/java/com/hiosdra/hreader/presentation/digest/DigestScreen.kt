package com.hiosdra.hreader.presentation.digest

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.curation.DailyDigest
import com.hiosdra.hreader.core.application.curation.DigestArticle
import com.hiosdra.hreader.core.application.curation.DigestTopic
import com.hiosdra.hreader.presentation.theme.sectionCardColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val READ_ARTICLE_ALPHA = 0.5f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DigestScreen(
    viewModel: DigestViewModel,
    onBack: () -> Unit,
    onOpenArticle: (Long) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    DigestUndoSnackbar(state.undo, snackbarHostState, viewModel)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { DigestTitle(state.date) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            state.digest?.let { digest ->
                ReviewBar(
                    targets = state.reviewTargets.size,
                    reviewed = digest.reviewedAt != null,
                    onFinish = viewModel::finishReview
                )
            }
        }
    ) { padding ->
        val digest = state.digest
        when {
            !state.loaded -> Unit
            digest == null -> EmptyDigest(
                state = state,
                onGenerate = viewModel::generate,
                onDismissMessage = viewModel::dismissMessage,
                modifier = Modifier.padding(padding)
            )
            else -> DigestContent(
                state = state,
                digest = digest,
                actions = DigestActions(
                    onOpenArticle = onOpenArticle,
                    onToggleKeep = viewModel::toggleKeep,
                    onMarkTopicRead = viewModel::markTopicRead,
                    onRefresh = viewModel::generate,
                    onDismissMessage = viewModel::dismissMessage
                ),
                contentPadding = padding
            )
        }
    }
}

private data class DigestActions(
    val onOpenArticle: (Long) -> Unit,
    val onToggleKeep: (Long) -> Unit,
    val onMarkTopicRead: (DigestTopic) -> Unit,
    val onRefresh: () -> Unit,
    val onDismissMessage: () -> Unit
)

@Composable
private fun DigestUndoSnackbar(undo: DigestUndo?, snackbarHostState: SnackbarHostState, viewModel: DigestViewModel) {
    undo ?: return
    val message = pluralStringResource(R.plurals.digest_marked_read, undo.entryIds.size, undo.entryIds.size)
    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(undo.id) {
        try {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(message, undoLabel, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) viewModel.undo()
        } finally {
            viewModel.dismissUndo(undo.id)
        }
    }
}

@Composable
private fun DigestTitle(date: LocalDate) {
    val locale = LocalLocale.current.platformLocale
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    Column {
        Text(stringResource(R.string.curation_digest_title), style = MaterialTheme.typography.titleMedium)
        Text(
            text = formatter.format(date),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyDigest(
    state: DigestUiState,
    onGenerate: () -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.digest_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.message?.let { DigestMessageCard(it, onDismissMessage) }
        GenerateButton(generating = state.generating, label = stringResource(R.string.digest_create), onClick = onGenerate)
    }
}

@Composable
private fun GenerateButton(generating: Boolean, label: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = onClick, enabled = !generating) { Text(label) }
        if (generating) {
            Spacer(Modifier.width(12.dp))
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.digest_generating),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DigestContent(
    state: DigestUiState,
    digest: DailyDigest,
    actions: DigestActions,
    contentPadding: PaddingValues
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "meta") {
            Text(
                text = pluralStringResource(R.plurals.digest_meta, digest.articleCount, digest.articleCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        state.message?.let { message ->
            item(key = "message") { DigestMessageCard(message, actions.onDismissMessage) }
        }
        if (state.newArticleCount > 0 || state.generating) {
            item(key = "refresh") { RefreshCard(state, actions.onRefresh) }
        }
        itemsIndexed(digest.topics, key = { index, _ -> "topic-$index" }) { _, topic ->
            TopicCard(topic = topic, state = state, actions = actions)
        }
        if (digest.otherArticles.isNotEmpty()) {
            item(key = "other") { OtherArticlesCard(digest.otherArticles, state, actions) }
        }
    }
}

@Composable
private fun RefreshCard(state: DigestUiState, onRefresh: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.newArticleCount > 0) {
                Text(
                    text = pluralStringResource(R.plurals.digest_new_articles, state.newArticleCount, state.newArticleCount),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            GenerateButton(generating = state.generating, label = stringResource(R.string.digest_refresh), onClick = onRefresh)
        }
    }
}

@Composable
private fun TopicCard(topic: DigestTopic, state: DigestUiState, actions: DigestActions) {
    val targets = state.topicTargets(topic).size
    Card(modifier = Modifier.fillMaxWidth(), colors = sectionCardColors()) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = topic.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (topic.summary.isNotBlank()) {
                    Text(text = topic.summary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            topic.articles.forEach { article -> DigestArticleRow(article, state, actions) }
            if (targets > 0) {
                TextButton(
                    onClick = { actions.onMarkTopicRead(topic) },
                    modifier = Modifier.padding(start = 4.dp)
                ) {
                    Text(pluralStringResource(R.plurals.digest_mark_topic_read, targets, targets))
                }
            }
        }
    }
}

@Composable
private fun OtherArticlesCard(articles: List<DigestArticle>, state: DigestUiState, actions: DigestActions) {
    Card(modifier = Modifier.fillMaxWidth(), colors = sectionCardColors()) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.digest_other_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.digest_other_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            articles.forEach { article -> DigestArticleRow(article, state, actions, keepable = false) }
        }
    }
}

@Composable
private fun DigestArticleRow(
    article: DigestArticle,
    state: DigestUiState,
    actions: DigestActions,
    keepable: Boolean = true
) {
    val unread = article.entryId in state.unread
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (unread) 1f else READ_ARTICLE_ALPHA),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable { actions.onOpenArticle(article.entryId) }
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = article.feedTitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(text = article.title, style = MaterialTheme.typography.bodyMedium)
        }
        if (keepable && unread) {
            val kept = article.entryId in state.kept
            IconToggleButton(checked = kept, onCheckedChange = { actions.onToggleKeep(article.entryId) }) {
                Icon(
                    imageVector = if (kept) Icons.Filled.Star else Icons.Outlined.Star,
                    contentDescription = stringResource(R.string.digest_keep_unread),
                    tint = if (kept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ReviewBar(targets: Int, reviewed: Boolean, onFinish: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Button(
                onClick = onFinish,
                enabled = targets > 0 || !reviewed,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    when {
                        targets > 0 -> pluralStringResource(R.plurals.digest_finish_review, targets, targets)
                        reviewed -> stringResource(R.string.digest_reviewed)
                        else -> stringResource(R.string.digest_mark_reviewed)
                    }
                )
            }
        }
    }
}

@Composable
private fun DigestMessageCard(message: DigestMessage, onDismiss: () -> Unit) {
    val text = when (message) {
        DigestMessage.NotEnoughArticles -> stringResource(R.string.digest_not_enough_articles)
        DigestMessage.ModelMissing -> stringResource(R.string.curation_message_model_missing)
        is DigestMessage.Failed -> listOfNotNull(stringResource(R.string.curation_message_failed), message.detail)
            .joinToString("\n")
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.curation_dismiss)) }
        }
    }
}

@Composable
fun DayDigestChipButton(chip: DayDigestChip, onClick: () -> Unit) {
    val label = when (chip) {
        is DayDigestChip.Topics -> pluralStringResource(R.plurals.digest_chip_topics, chip.count, chip.count)
        DayDigestChip.Reviewed -> stringResource(R.string.digest_chip_reviewed)
        DayDigestChip.Create -> stringResource(R.string.digest_chip_create)
    }
    AssistChip(
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        leadingIcon = if (chip == DayDigestChip.Reviewed) {
            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
        } else {
            null
        }
    )
}
