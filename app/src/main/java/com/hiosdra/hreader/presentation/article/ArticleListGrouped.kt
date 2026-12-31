package com.hiosdra.hreader.presentation.article

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.domain.model.ArticleListEntry
import com.hiosdra.hreader.core.domain.model.ArticleListItem
import com.hiosdra.hreader.core.domain.model.isRead
import com.hiosdra.hreader.presentation.components.ReadableWidth
import com.hiosdra.hreader.presentation.theme.HReaderSpacing
import com.hiosdra.hreader.presentation.theme.Motion
import com.hiosdra.hreader.presentation.theme.MotionDuration
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

private const val ARTICLE_CONTENT_TYPE = "article"
private const val DAY_CONTENT_TYPE = "day"

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArticleListGrouped(
    items: LazyPagingItems<ArticleListItem>,
    modifier: Modifier,
    listState: LazyListState,
    onOpen: (Long) -> Unit,
    onCheckedChange: (entryId: Long, checked: Boolean) -> Unit,
    onShowRelatedSources: (Long) -> Unit,
    readStateAnimationEnabled: Boolean,
    showFeed: Boolean,
    contentPadding: PaddingValues = PaddingValues(),
    onImpressions: (Set<Long>) -> Unit = {},
) {
    TrackListImpressions(listState = listState, onImpressions = onImpressions)
    val snapshot = items.itemSnapshotList.items
    val locale = LocalLocale.current.platformLocale
    val timeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
    }
    val unknownFeedTitle = stringResource(R.string.article_unknown_feed)
    val separatorIndices = remember(snapshot) {
        snapshot.mapIndexedNotNull { index, item ->
            index.takeIf { item is ArticleListItem.DayHeader }
        }
    }

    ReadableWidth(modifier.background(MaterialTheme.colorScheme.background), contentPadding) { readablePadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = readablePadding
        ) {
            var rangeStart = 0
            separatorIndices.forEach { separatorIndex ->
                articleRange(
                    pagingItems = items,
                    snapshot = snapshot,
                    start = rangeStart,
                    endExclusive = separatorIndex,
                    onOpen = onOpen,
                    onCheckedChange = onCheckedChange,
                    onShowRelatedSources = onShowRelatedSources,
                    readStateAnimationEnabled = readStateAnimationEnabled,
                    showFeed = showFeed,
                    timeFormatter = timeFormatter,
                    dateFormatter = dateFormatter,
                    unknownFeedTitle = unknownFeedTitle
                )
                val separator = snapshot[separatorIndex] as ArticleListItem.DayHeader
                stickyHeader(
                    key = "day-${separator.date}",
                    contentType = DAY_CONTENT_TYPE
                ) {
                    DayHeader(separator.date, dateFormatter, animatedRow(readStateAnimationEnabled))
                }
                rangeStart = separatorIndex + 1
            }
            articleRange(
                pagingItems = items,
                snapshot = snapshot,
                start = rangeStart,
                endExclusive = snapshot.size,
                onOpen = onOpen,
                onCheckedChange = onCheckedChange,
                onShowRelatedSources = onShowRelatedSources,
                readStateAnimationEnabled = readStateAnimationEnabled,
                showFeed = showFeed,
                timeFormatter = timeFormatter,
                dateFormatter = dateFormatter,
                unknownFeedTitle = unknownFeedTitle
            )
            when (val append = items.loadState.append) {
                is LoadState.Loading -> item(key = "append-spinner") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }

                is LoadState.Error -> item(key = "append-error") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.article_more_error),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        TextButton(onClick = { items.retry() }) { Text(stringResource(R.string.action_retry)) }
                    }
                }

                else -> Unit
            }
        }
        ListVerticalScrollbar(
            listState = listState,
            modifier = Modifier
                .fillMaxSize()
                .wrapContentSize(Alignment.CenterEnd)
                .padding(end = 2.dp)
        )
    }
}

@Composable
private fun ListVerticalScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val metrics by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            var totalSize = 0
            var articleCount = 0
            for (i in visibleItems.indices) {
                val info = visibleItems[i]
                if (info.contentType == ARTICLE_CONTENT_TYPE && info.size > 0) {
                    totalSize += info.size
                    articleCount++
                }
            }
            val averageArticleSizePx = if (articleCount > 0) {
                (totalSize.toDouble() / articleCount).roundToInt()
            } else {
                0
            }
            listScrollbarMetrics(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                totalItemsCount = layoutInfo.totalItemsCount,
                averageItemSizePx = averageArticleSizePx,
                viewportSizePx = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset,
                isAtEnd = !listState.canScrollForward && listState.canScrollBackward
            )
        }
    }
    VerticalScrollbar(metrics = metrics, modifier = modifier)
}

private fun LazyListScope.articleRange(
    pagingItems: LazyPagingItems<ArticleListItem>,
    snapshot: List<ArticleListItem>,
    start: Int,
    endExclusive: Int,
    onOpen: (Long) -> Unit,
    onCheckedChange: (entryId: Long, checked: Boolean) -> Unit,
    onShowRelatedSources: (Long) -> Unit,
    readStateAnimationEnabled: Boolean,
    showFeed: Boolean,
    timeFormatter: DateTimeFormatter,
    dateFormatter: DateTimeFormatter,
    unknownFeedTitle: String
) {
    if (start >= endExclusive) return
    items(
        count = endExclusive - start,
        key = { offset -> itemKey(snapshot[start + offset]) },
        contentType = { offset -> itemContentType(snapshot[start + offset]) }
    ) { offset ->
        val index = start + offset
        val item = snapshot.getIfInBounds(index, pagingItems.itemCount) ?: return@items
        try {
            pagingItems[index] ?: return@items
        } catch (_: IndexOutOfBoundsException) {
            return@items
        }
        when (item) {
            is ArticleListItem.Article -> {
                val rowModel = remember(item.entry, timeFormatter, unknownFeedTitle) {
                    item.entry.toArticleRowModel(timeFormatter, unknownFeedTitle)
                }
                ArticleRow(
                    entry = rowModel,
                    onOpen = onOpen,
                    onCheckedChange = onCheckedChange,
                    onShowRelatedSources = onShowRelatedSources,
                    readStateAnimationEnabled = readStateAnimationEnabled,
                    showFeed = showFeed,
                    modifier = animatedRow(readStateAnimationEnabled)
                )
            }

            is ArticleListItem.DayHeader -> DayHeader(item.date, dateFormatter)
        }
    }
}

private fun LazyItemScope.animatedRow(enabled: Boolean): Modifier =
    if (enabled) {
        Modifier.animateItem(
            fadeInSpec = Motion.standard(),
            placementSpec = Motion.enter(MotionDuration.SCREEN),
            fadeOutSpec = Motion.exit()
        )
    } else {
        Modifier
    }

internal fun <T> List<T>.getIfInBounds(index: Int, upperBound: Int): T? =
    if (index in 0 until upperBound) getOrNull(index) else null

private fun ArticleListEntry.toArticleRowModel(
    timeFormatter: DateTimeFormatter,
    unknownFeedTitle: String
): ArticleRowModel = ArticleRowModel(
    id = id,
    title = title,
    preview = preview,
    feedId = feed.id,
    feedTitle = feed.title.ifBlank { unknownFeedTitle },
    publishedTime = timeFormatter.format(publishedAt),
    isRead = isRead,
    relatedStoryCount = relatedStoryCount
)

private fun itemKey(item: ArticleListItem): String = when (item) {
    is ArticleListItem.Article -> "$ARTICLE_ITEM_KEY_PREFIX${item.entry.id}"
    is ArticleListItem.DayHeader -> "day-${item.date}"
}

private fun itemContentType(item: ArticleListItem): String = when (item) {
    is ArticleListItem.Article -> ARTICLE_CONTENT_TYPE
    is ArticleListItem.DayHeader -> DAY_CONTENT_TYPE
}

@Composable
private fun DayHeader(
    date: LocalDate,
    dateFormatter: DateTimeFormatter,
    modifier: Modifier = Modifier
) {
    val formattedDate = remember(date, dateFormatter) { date.format(dateFormatter) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .padding(
                    start = HReaderSpacing.space4,
                    end = HReaderSpacing.space4,
                    top = HReaderSpacing.space2,
                    bottom = HReaderSpacing.space2
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formattedDate,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

internal data class ArticleDay(
    val date: LocalDate,
    val startIndex: Int,
    val size: Int
)

internal fun List<ArticleListEntry>.groupIntoDays(): List<ArticleDay> {
    if (isEmpty()) return emptyList()
    val zone = ZoneId.systemDefault()
    val days = mutableListOf<ArticleDay>()
    var runStart = 0
    var runDate = this[0].publishedAt.atZone(zone).toLocalDate()

    forEachIndexed { index, entry ->
        val date = entry.publishedAt.atZone(zone).toLocalDate()
        if (date != runDate) {
            days += ArticleDay(runDate, runStart, index - runStart)
            runStart = index
            runDate = date
        }
    }
    days += ArticleDay(runDate, runStart, size - runStart)
    return days
}
