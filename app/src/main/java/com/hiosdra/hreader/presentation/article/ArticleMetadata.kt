package com.hiosdra.hreader.presentation.article

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.ai.ArticleAiPhase
import com.hiosdra.hreader.core.application.ai.ArticleAiProgress
import com.hiosdra.hreader.core.application.ai.AiProvider
import com.hiosdra.hreader.core.domain.model.CredibilityReport
import com.hiosdra.hreader.presentation.theme.HReaderSpacing
import com.hiosdra.hreader.presentation.theme.Motion

private enum class CloudAiAction {
    SUMMARY,
    ARTICLE_SUMMARY,
    CREDIBILITY
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArticleMetadata(
    author: String?,
    dateText: String,
    readingTimeMinutes: Int?,
    isOnline: Boolean = true,
    aiProvider: AiProvider = AiProvider.OPENROUTER,
    aiOverview: String? = null,
    isGeneratingOverview: Boolean = false,
    aiOverviewProgress: ArticleAiProgress? = null,
    onAiOverviewClick: (() -> Unit)? = null,
    credibilityEnabled: Boolean = false,
    credibilityReport: CredibilityReport? = null,
    isAnalyzingCredibility: Boolean = false,
    onAnalyzeCredibility: ((Boolean) -> Unit)? = null,
    aiArticleSummary: String? = null,
    isGeneratingArticleSummary: Boolean = false,
    aiArticleSummaryProgress: ArticleAiProgress? = null,
    onAiArticleSummaryClick: (() -> Unit)? = null,
    leadingActions: @Composable () -> Unit = {},
    trailingActions: @Composable () -> Unit = {}
) {
    var isAiExpanded by rememberSaveable { mutableStateOf(false) }
    var isArticleSummaryExpanded by rememberSaveable { mutableStateOf(false) }
    var isCredibilityExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingCloudAction by rememberSaveable { mutableStateOf<CloudAiAction?>(null) }

    val aiOverviewClick = onAiOverviewClick
    val aiArticleSummaryClick = onAiArticleSummaryClick
    val analyzeCredibility = if (credibilityEnabled) onAnalyzeCredibility else null
    val isLocalAi = aiProvider == AiProvider.GEMMA_LOCAL

    fun startAiAction(action: CloudAiAction, start: () -> Unit) {
        if (isLocalAi) {
            start()
        } else {
            pendingCloudAction = action
        }
    }

    val metadata = buildList {
        if (!author.isNullOrBlank()) add(author)
        add(dateText)
        if (readingTimeMinutes != null && readingTimeMinutes > 0) {
            add(pluralStringResource(R.plurals.article_reading_time_minutes, readingTimeMinutes, readingTimeMinutes))
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = metadata.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HReaderSpacing.space2),
            horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space2),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            leadingActions()
            if (aiOverviewClick != null) {
                AiActionChip(
                    label = stringResource(R.string.article_ai_summary),
                    iconRes = R.drawable.ic_auto_awesome_24,
                    expanded = isAiExpanded,
                    available = aiOverview != null,
                    generating = isGeneratingOverview,
                    enabled = isGeneratingOverview || aiOverview != null || isOnline || isLocalAi,
                    onClick = {
                        if (aiOverview != null || isGeneratingOverview) {
                            isAiExpanded = !isAiExpanded
                        } else {
                            isAiExpanded = true
                            startAiAction(CloudAiAction.SUMMARY, aiOverviewClick)
                        }
                    }
                )
            }
            if (aiArticleSummaryClick != null) {
                AiActionChip(
                    label = stringResource(R.string.article_ai_article_summary),
                    iconRes = R.drawable.ic_subject_24,
                    expanded = isArticleSummaryExpanded,
                    available = aiArticleSummary != null,
                    generating = isGeneratingArticleSummary,
                    enabled = isGeneratingArticleSummary || aiArticleSummary != null || isOnline || isLocalAi,
                    onClick = {
                        if (aiArticleSummary != null || isGeneratingArticleSummary) {
                            isArticleSummaryExpanded = !isArticleSummaryExpanded
                        } else {
                            isArticleSummaryExpanded = true
                            startAiAction(CloudAiAction.ARTICLE_SUMMARY, aiArticleSummaryClick)
                        }
                    }
                )
            }
            if (analyzeCredibility != null) {
                CredibilityChip(
                    report = credibilityReport,
                    isAnalyzing = isAnalyzingCredibility,
                    enabled = credibilityReport != null || isOnline || isLocalAi,
                    onClick = {
                        if (credibilityReport == null) {
                            isCredibilityExpanded = true
                            startAiAction(CloudAiAction.CREDIBILITY) { analyzeCredibility(false) }
                        } else {
                            isCredibilityExpanded = !isCredibilityExpanded
                        }
                    }
                )
            }
            trailingActions()
        }

        AiPanel(
            visible = isAiExpanded && (aiOverview != null || isGeneratingOverview),
            title = stringResource(R.string.article_ai_summary),
            iconRes = R.drawable.ic_auto_awesome_24,
            text = aiOverview,
            generating = isGeneratingOverview,
            progressLabel = articleAiProgressLabel(aiOverviewProgress),
            draftTitle = stringResource(R.string.article_ai_working_summary),
            draft = aiOverviewProgress?.draft
        )
        AiPanel(
            visible = isArticleSummaryExpanded && (aiArticleSummary != null || isGeneratingArticleSummary),
            title = stringResource(R.string.article_ai_article_summary),
            iconRes = R.drawable.ic_subject_24,
            text = aiArticleSummary,
            generating = isGeneratingArticleSummary,
            progressLabel = articleAiProgressLabel(
                aiArticleSummaryProgress,
                R.string.article_generating_article_summary
            ),
            draftTitle = stringResource(R.string.article_ai_working_article_summary),
            draft = aiArticleSummaryProgress?.draft
        )

        if (credibilityEnabled && (credibilityReport != null || isAnalyzingCredibility)) {
            AnimatedVisibility(
                visible = isCredibilityExpanded,
                enter = Motion.expand(),
                exit = Motion.collapse()
            ) {
                AnimatedContent(
                    targetState = isAnalyzingCredibility,
                    transitionSpec = { Motion.contentFade() },
                    label = "credibility content"
                ) { analyzing ->
                    CredibilityCard(
                        report = credibilityReport,
                        isAnalyzing = analyzing,
                        onReanalyze = {
                            analyzeCredibility?.let { callback ->
                                startAiAction(CloudAiAction.CREDIBILITY) { callback(true) }
                            }
                        }
                    )
                }
            }
        }

        pendingCloudAction?.let { action ->
            AlertDialog(
                onDismissRequest = { pendingCloudAction = null },
                title = { Text(stringResource(R.string.article_ai_cloud_confirmation_title)) },
                text = {
                    Text(
                        stringResource(
                            when (action) {
                                CloudAiAction.SUMMARY -> R.string.article_ai_cloud_summary_confirmation
                                CloudAiAction.ARTICLE_SUMMARY -> R.string.article_ai_cloud_article_summary_confirmation
                                CloudAiAction.CREDIBILITY -> R.string.article_ai_cloud_credibility_confirmation
                            }
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingCloudAction = null
                            when (action) {
                                CloudAiAction.SUMMARY -> aiOverviewClick?.invoke()
                                CloudAiAction.ARTICLE_SUMMARY -> aiArticleSummaryClick?.invoke()
                                CloudAiAction.CREDIBILITY -> analyzeCredibility?.invoke(false)
                            }
                        }
                    ) {
                        Text(stringResource(R.string.article_ai_cloud_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingCloudAction = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

@Composable
private fun articleAiProgressLabel(
    progress: ArticleAiProgress?,
    fallbackResourceId: Int = R.string.article_generating_summary
): String = when (progress?.phase) {
    ArticleAiPhase.PREPARING -> stringResource(R.string.article_ai_preparing)
    ArticleAiPhase.LOADING_MODEL -> stringResource(R.string.article_ai_loading_model)
    ArticleAiPhase.COMPACTING -> progressPartLabel(
        progress,
        R.string.article_ai_compacting
    )
    ArticleAiPhase.THINKING -> progressPartLabel(
        progress,
        R.string.article_ai_thinking
    )
    ArticleAiPhase.STREAMING -> progressPartLabel(
        progress,
        R.string.article_ai_streaming
    )
    ArticleAiPhase.FINALIZING -> stringResource(R.string.article_ai_finalizing)
    null -> stringResource(fallbackResourceId)
}

@Composable
private fun progressPartLabel(progress: ArticleAiProgress, resourceId: Int): String =
    if (progress.part > 0 && progress.totalParts > 0) {
        stringResource(resourceId, progress.part, progress.totalParts)
    } else {
        stringResource(R.string.article_generating_summary)
    }
