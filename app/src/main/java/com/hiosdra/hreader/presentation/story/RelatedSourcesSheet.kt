package com.hiosdra.hreader.presentation.story

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.story.StoryArticle
import com.hiosdra.hreader.presentation.components.FeedIcon
import com.hiosdra.hreader.presentation.theme.HReaderSpacing
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RelatedSourcesSheet(viewModel: RelatedSourcesViewModel, onOpen: (Long) -> Unit) {
    val sources by viewModel.sources.collectAsStateWithLifecycle()
    if (sources.isEmpty()) return
    ModalBottomSheet(
        onDismissRequest = viewModel::dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        RelatedSourcesList(
            sources = sources,
            onOpen = { articleId ->
                viewModel.dismiss()
                onOpen(articleId)
            }
        )
    }
}

@Composable
internal fun RelatedSourcesList(sources: List<StoryArticle>, onOpen: (Long) -> Unit) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    LazyColumn(contentPadding = PaddingValues(bottom = HReaderSpacing.space4)) {
        item(key = "title") {
            Text(
                text = stringResource(R.string.related_sources_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .padding(
                        start = HReaderSpacing.space6,
                        end = HReaderSpacing.space6,
                        bottom = HReaderSpacing.space2
                    )
                    .semantics { heading() }
            )
        }
        items(sources, key = { it.id }) { source ->
            RelatedSourceRow(
                source = source,
                publishedAt = dateFormatter.format(source.publishedAt),
                onClick = { onOpen(source.id) }
            )
        }
    }
}

@Composable
private fun RelatedSourceRow(source: StoryArticle, publishedAt: String, onClick: () -> Unit) {
    val feedTitle = source.feedTitle.ifBlank { stringResource(R.string.article_unknown_feed) }
    val readState = stringResource(if (source.isRead) R.string.article_read else R.string.article_unread)
    Row(
        horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space4),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = readState }
            .padding(horizontal = HReaderSpacing.space6, vertical = HReaderSpacing.space3)
    ) {
        FeedIcon(source.feedId, feedTitle, size = 32.dp)
        Column(
            verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space1),
            modifier = Modifier.weight(1f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)
            ) {
                if (!source.isRead) UnreadMarker()
                Text(
                    text = feedTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = source.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (source.isRead) FontWeight.Normal else FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = publishedAt,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UnreadMarker() {
    Box(
        modifier = Modifier
            .size(8.dp)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
    )
}
