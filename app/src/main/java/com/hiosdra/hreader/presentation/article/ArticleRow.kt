package com.hiosdra.hreader.presentation.article

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.components.FeedIcon
import com.hiosdra.hreader.presentation.components.ReadToggle
import com.hiosdra.hreader.presentation.theme.HReaderSpacing
import com.hiosdra.hreader.presentation.theme.Motion

@Composable
internal fun ArticleRow(
    entry: ArticleRowModel,
    onOpen: (Long) -> Unit,
    onCheckedChange: (entryId: Long, checked: Boolean) -> Unit,
    readStateAnimationEnabled: Boolean,
    showFeed: Boolean,
    modifier: Modifier = Modifier
) {
    val checked = entry.isRead
    val readStateDescription = stringResource(
        if (checked) R.string.article_read else R.string.article_unread
    )
    val readStatusActionDescription = stringResource(readStatusActionLabel(checked))

    val targetAlpha = if (checked) 0.70f else 1f
    val contentAlpha = if (readStateAnimationEnabled) {
        animateFloatAsState(
            targetValue = targetAlpha,
            animationSpec = Motion.standard(),
            label = "alpha"
        ).value
    } else {
        targetAlpha
    }
    val titleWeight = if (checked) FontWeight.Normal else FontWeight.SemiBold
    val targetIndicatorColor = if (checked) {
        MaterialTheme.colorScheme.outline
    } else {
        MaterialTheme.colorScheme.primary
    }
    val indicatorColor = if (readStateAnimationEnabled) {
        animateColorAsState(
            targetValue = targetIndicatorColor,
            animationSpec = Motion.standard(),
            label = "indicator"
        ).value
    } else {
        targetIndicatorColor
    }
    val targetIndicatorScale = if (checked) 0.6f else 1f
    val indicatorScale = if (readStateAnimationEnabled) {
        animateFloatAsState(
            targetValue = targetIndicatorScale,
            animationSpec = Motion.standard(),
            label = "indicator scale"
        ).value
    } else {
        targetIndicatorScale
    }

    val onRowClick = remember(entry.id, onOpen) { { onOpen(entry.id) } }
    val onReadToggle = remember(entry.id, onCheckedChange) {
        { nextChecked: Boolean -> onCheckedChange(entry.id, nextChecked) }
    }

    Card(
        onClick = onRowClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Button
                stateDescription = readStateDescription
            },
        shape = RoundedCornerShape(0.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = HReaderSpacing.space4,
                        top = HReaderSpacing.space3,
                        end = HReaderSpacing.space2,
                        bottom = HReaderSpacing.space4
                    ),
                horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space2),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).alpha(contentAlpha)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = HReaderSpacing.space1)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .scale(indicatorScale)
                                .clip(CircleShape)
                                .background(indicatorColor)
                                .clearAndSetSemantics { }
                        )
                        Spacer(modifier = Modifier.width(HReaderSpacing.space2))
                        if (showFeed) {
                            FeedIcon(entry.feedId, entry.feedTitle, size = 18.dp)
                            Spacer(modifier = Modifier.width(HReaderSpacing.space2))
                            Text(
                                text = entry.feedTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(HReaderSpacing.space2))
                        }
                        Text(
                            text = entry.publishedTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (entry.relatedStoryCount > 0) {
                            Spacer(modifier = Modifier.width(HReaderSpacing.space2))
                            Text(
                                text = pluralStringResource(
                                    R.plurals.article_related_sources,
                                    entry.relatedStoryCount,
                                    entry.relatedStoryCount
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = titleWeight),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = HReaderSpacing.space1)
                    )
                    entry.preview?.takeIf { it.isNotBlank() }?.let { preview ->
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                ReadToggle(
                    isRead = checked,
                    actionLabel = readStatusActionDescription,
                    animated = readStateAnimationEnabled,
                    onChange = onReadToggle
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = HReaderSpacing.space4),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        }
    }
}
