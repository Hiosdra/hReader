package com.hiosdra.hreader.presentation.article

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

internal const val LIST_IMPRESSION_MIN_VISIBLE_MILLIS = 1_000L
private const val LIST_IMPRESSION_TICK_MILLIS = 250L
private const val LIST_IMPRESSION_MIN_VISIBLE_FRACTION = 0.5f
internal const val ARTICLE_ITEM_KEY_PREFIX = "article-"

internal class ListImpressionTracker(
    private val minVisibleMillis: Long = LIST_IMPRESSION_MIN_VISIBLE_MILLIS
) {
    private val visibleSince = mutableMapOf<Long, Long>()
    private val counted = mutableSetOf<Long>()

    fun update(visibleIds: Set<Long>, nowMillis: Long): Set<Long> {
        val qualified = visibleSince
            .filter { (id, since) -> id !in counted && nowMillis - since >= minVisibleMillis }
            .keys
            .toSet()
        counted += qualified
        visibleSince.keys.retainAll(visibleIds)
        counted.retainAll(visibleIds)
        visibleIds.forEach { visibleSince.putIfAbsent(it, nowMillis) }
        return qualified
    }
}

internal fun visibleArticleIds(layoutInfo: LazyListLayoutInfo): Set<Long> {
    val viewportStart = layoutInfo.viewportStartOffset
    val viewportEnd = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    return layoutInfo.visibleItemsInfo
        .filter { item ->
            if (item.size <= 0) return@filter false
            val shown = minOf(item.offset + item.size, viewportEnd) - maxOf(item.offset, viewportStart)
            shown >= item.size * LIST_IMPRESSION_MIN_VISIBLE_FRACTION
        }
        .mapNotNull { item ->
            (item.key as? String)?.removePrefix(ARTICLE_ITEM_KEY_PREFIX)
                ?.takeIf { item.key != it }
                ?.toLongOrNull()
        }
        .toSet()
}

@Composable
internal fun TrackListImpressions(
    listState: LazyListState,
    onImpressions: (Set<Long>) -> Unit
) {
    val latestOnImpressions = rememberUpdatedState(onImpressions)
    LaunchedEffect(listState) {
        val tracker = ListImpressionTracker()
        snapshotFlow { visibleArticleIds(listState.layoutInfo) }
            .distinctUntilChanged()
            .collectLatest { visibleIds ->
                while (true) {
                    tracker.update(visibleIds, System.currentTimeMillis())
                        .takeIf { it.isNotEmpty() }
                        ?.let(latestOnImpressions.value)
                    delay(LIST_IMPRESSION_TICK_MILLIS)
                }
            }
    }
}
