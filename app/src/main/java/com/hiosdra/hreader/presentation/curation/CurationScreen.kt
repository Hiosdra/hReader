package com.hiosdra.hreader.presentation.curation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.curation.DailyDigest
import com.hiosdra.hreader.core.application.curation.DigestTopic
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.curation.MuteRuleProposal
import com.hiosdra.hreader.presentation.theme.sectionCardColors
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurationScreen(
    viewModel: CurationViewModel,
    onBack: () -> Unit,
    onOpenArticle: (Long) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.curation_title), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "intro") {
                Text(
                    text = stringResource(R.string.curation_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            state.message?.let { message ->
                item(key = "message") { CurationMessageCard(message, onDismiss = viewModel::dismissMessage) }
            }
            digestSection(
                digest = state.curation.digests.firstOrNull(),
                running = state.runningTask == CurationTask.DIGEST,
                enabled = state.runningTask == null,
                onGenerate = viewModel::writeDigest,
                onOpenArticle = onOpenArticle
            )
            proposalSection(
                proposals = state.curation.proposals,
                running = state.runningTask == CurationTask.SUGGESTIONS,
                enabled = state.runningTask == null,
                onSuggest = viewModel::suggestRules,
                onAccept = viewModel::acceptProposal,
                onReject = viewModel::rejectProposal
            )
            ruleSection(rules = state.curation.rules, onRemove = viewModel::removeRule)
        }
    }
}

private fun LazyListScope.digestSection(
    digest: DailyDigest?,
    running: Boolean,
    enabled: Boolean,
    onGenerate: () -> Unit,
    onOpenArticle: (Long) -> Unit
) {
    item(key = "digest-header") {
        SectionHeader(
            title = stringResource(R.string.curation_digest_title),
            actionLabel = stringResource(R.string.curation_digest_generate),
            running = running,
            enabled = enabled,
            onAction = onGenerate
        )
    }
    if (digest == null) {
        item(key = "digest-empty") { EmptyText(stringResource(R.string.curation_digest_empty)) }
        return
    }
    item(key = "digest-meta") { DigestMeta(digest) }
    itemsIndexed(digest.topics, key = { index, _ -> "topic-$index" }) { _, topic -> DigestTopicCard(topic, onOpenArticle) }
}

private fun LazyListScope.proposalSection(
    proposals: List<MuteRuleProposal>,
    running: Boolean,
    enabled: Boolean,
    onSuggest: () -> Unit,
    onAccept: (String) -> Unit,
    onReject: (String) -> Unit
) {
    item(key = "proposals-header") {
        SectionHeader(
            title = stringResource(R.string.curation_proposals_title),
            actionLabel = stringResource(R.string.curation_proposals_suggest),
            running = running,
            enabled = enabled,
            onAction = onSuggest
        )
    }
    if (proposals.isEmpty()) {
        item(key = "proposals-empty") { EmptyText(stringResource(R.string.curation_proposals_empty)) }
        return
    }
    items(proposals, key = { "proposal-${it.id}" }) { proposal ->
        ProposalCard(proposal, onAccept = { onAccept(proposal.id) }, onReject = { onReject(proposal.id) })
    }
}

private fun LazyListScope.ruleSection(rules: List<MuteRule>, onRemove: (String) -> Unit) {
    item(key = "rules-header") {
        Text(
            text = stringResource(R.string.curation_rules_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
    if (rules.isEmpty()) {
        item(key = "rules-empty") { EmptyText(stringResource(R.string.curation_rules_empty)) }
        return
    }
    items(rules, key = { "rule-${it.id}" }) { rule -> RuleRow(rule, onRemove = { onRemove(rule.id) }) }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String,
    running: Boolean,
    enabled: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (running) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        TextButton(onClick = onAction, enabled = enabled) { Text(actionLabel) }
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun DigestMeta(digest: DailyDigest) {
    val locale = LocalLocale.current.platformLocale
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    Text(
        text = pluralStringResource(
            R.plurals.curation_digest_meta,
            digest.articleCount,
            formatter.format(digest.date),
            digest.articleCount
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun DigestTopicCard(topic: DigestTopic, onOpenArticle: (Long) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = sectionCardColors()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text = topic.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (topic.summary.isNotBlank()) {
                Text(text = topic.summary, style = MaterialTheme.typography.bodyMedium)
            }
            topic.articles.forEach { article ->
                Text(
                    text = "${article.feedTitle} · ${article.title}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenArticle(article.entryId) }
                        .padding(vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ProposalCard(proposal: MuteRuleProposal, onAccept: () -> Unit, onReject: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = sectionCardColors()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.curation_proposal_heading, proposal.name, proposal.feedTitle),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(R.string.curation_keywords, proposal.keywords.joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.curation_proposal_matches, proposal.matchingCount, proposal.sampleSize),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (proposal.reason.isNotBlank()) {
                Text(text = proposal.reason, style = MaterialTheme.typography.bodySmall)
            }
            proposal.examples.forEach { example ->
                Text(
                    text = "• $example",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                FilledTonalButton(onClick = onAccept) { Text(stringResource(R.string.curation_accept)) }
                OutlinedButton(onClick = onReject) { Text(stringResource(R.string.curation_reject)) }
            }
        }
    }
}

@Composable
private fun RuleRow(rule: MuteRule, onRemove: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = sectionCardColors()) {
        Row(modifier = Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier
                .weight(1f)
                .padding(vertical = 12.dp)) {
                Text(
                    text = stringResource(R.string.curation_proposal_heading, rule.name, rule.feedTitle),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = stringResource(R.string.curation_keywords, rule.keywords.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.curation_remove_rule))
            }
        }
    }
}

@Composable
private fun CurationMessageCard(message: CurationMessage, onDismiss: () -> Unit) {
    val text = when (message) {
        CurationMessage.DigestReady -> stringResource(R.string.curation_message_digest_ready)
        is CurationMessage.SuggestionsReady -> pluralStringResource(
            R.plurals.curation_message_suggestions_ready,
            message.pending,
            message.pending
        )
        CurationMessage.NotEnoughArticles -> stringResource(R.string.curation_message_not_enough_articles)
        CurationMessage.ModelMissing -> stringResource(R.string.curation_message_model_missing)
        is CurationMessage.Failed -> listOfNotNull(
            stringResource(R.string.curation_message_failed),
            message.detail
        ).joinToString("\n")
        is CurationMessage.RuleAccepted -> pluralStringResource(
            R.plurals.curation_message_rule_accepted,
            message.mutedArticles,
            message.mutedArticles
        )
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.curation_dismiss)) }
        }
    }
}
