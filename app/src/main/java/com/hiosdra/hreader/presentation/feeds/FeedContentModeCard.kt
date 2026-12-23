package com.hiosdra.hreader.presentation.feeds

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.domain.model.FeedContentAssessment
import com.hiosdra.hreader.core.domain.model.FeedContentFinding
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import com.hiosdra.hreader.presentation.settings.SettingsCard
import com.hiosdra.hreader.presentation.theme.HReaderSpacing

@Composable
internal fun FeedContentModeCard(
    selected: FeedContentMode,
    assessment: FeedContentAssessment?,
    enabled: Boolean,
    onSelect: (FeedContentMode) -> Unit
) {
    SettingsCard {
        Column(Modifier.padding(vertical = HReaderSpacing.space3)) {
            Text(
                text = stringResource(R.string.feeds_content_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .padding(horizontal = HReaderSpacing.space4)
                    .semantics { heading() }
            )
            if (assessment != null) {
                Text(
                    text = assessmentReason(assessment),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HReaderSpacing.space4)
                )
            }
            Column(Modifier.selectableGroup().padding(top = HReaderSpacing.space1)) {
                FeedContentMode.entries.forEach { mode ->
                    ContentModeOption(
                        title = stringResource(mode.titleRes()),
                        description = stringResource(mode.descriptionRes(assessment)),
                        selected = mode == selected,
                        recommended = mode == assessment?.recommendedMode,
                        enabled = enabled,
                        onClick = { onSelect(mode) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContentModeOption(
    title: String,
    description: String,
    selected: Boolean,
    recommended: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = HReaderSpacing.space4, vertical = HReaderSpacing.space3),
        horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space4),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space2),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = title, style = MaterialTheme.typography.bodyLarge)
                if (recommended) RecommendedBadge()
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RecommendedBadge() {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Text(
            text = stringResource(R.string.feeds_content_recommended),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = HReaderSpacing.space2, vertical = HReaderSpacing.space1 / 2)
        )
    }
}

@Composable
private fun assessmentReason(assessment: FeedContentAssessment): String = when (assessment.finding) {
    FeedContentFinding.TEASER -> stringResource(
        R.string.feeds_content_reason_teaser,
        assessment.feedSharePercent,
        assessment.sampleCount
    )
    FeedContentFinding.COMPLETE -> stringResource(R.string.feeds_content_reason_complete, assessment.sampleCount)
    FeedContentFinding.PICTURES -> stringResource(R.string.feeds_content_reason_pictures, assessment.sampleCount)
}

@StringRes
private fun FeedContentMode.titleRes(): Int = when (this) {
    FeedContentMode.AUTOMATIC -> R.string.feeds_content_automatic
    FeedContentMode.FULL_ARTICLE -> R.string.feeds_content_full
    FeedContentMode.FEED_ONLY -> R.string.feeds_content_feed
}

@StringRes
private fun FeedContentMode.descriptionRes(assessment: FeedContentAssessment?): Int = when (this) {
    FeedContentMode.AUTOMATIC -> if (assessment?.recommendedMode == FeedContentMode.FEED_ONLY) {
        R.string.feeds_content_automatic_uses_feed
    } else {
        R.string.feeds_content_automatic_uses_full
    }
    FeedContentMode.FULL_ARTICLE -> R.string.feeds_content_full_description
    FeedContentMode.FEED_ONLY -> R.string.feeds_content_feed_description
}
