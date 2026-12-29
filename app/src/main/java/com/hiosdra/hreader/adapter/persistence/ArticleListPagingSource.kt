package com.hiosdra.hreader.adapter.persistence

import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.InvalidationTracker
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleListItem
import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

internal class ArticleListPagingSource(
    private val invalidationTracker: InvalidationTracker?,
    tables: Array<String>,
    private val loadPage: suspend (limit: Int, offset: Int) -> List<ArticleListItem>
) : PagingSource<Int, ArticleListItem>() {
    private val registered = AtomicBoolean(false)
    private val observer = object : InvalidationTracker.Observer(tables) {
        override fun onInvalidated(tables: Set<String>) {
            invalidate()
        }
    }

    init {
        registerInvalidatedCallback {
            if (registered.compareAndSet(true, false)) {
                invalidationTracker?.removeObserver(observer)
            }
        }
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ArticleListItem> {
        if (invalidationTracker != null && registered.compareAndSet(false, true)) {
            invalidationTracker.addWeakObserver(observer)
        }
        val key = params.key ?: 0
        val offset = when (params) {
            is LoadParams.Prepend -> (key - params.loadSize).coerceAtLeast(0)
            else -> key
        }
        val loadSize = when (params) {
            is LoadParams.Prepend -> key - offset
            else -> params.loadSize
        }
        if (loadSize <= 0) {
            return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
        }
        return try {
            val fetched = loadPage(loadSize + 1, offset)
            val hasMore = fetched.size > loadSize
            val page = if (hasMore) fetched.subList(0, loadSize) else fetched
            if (invalid) {
                LoadResult.Invalid()
            } else {
                LoadResult.Page(
                    data = page,
                    prevKey = offset.takeIf { it > 0 },
                    nextKey = if (hasMore) offset + page.size else null
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            LoadResult.Error(error)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, ArticleListItem>): Int? {
        val anchorPosition = state.anchorPosition ?: return null
        val pageSize = state.config.pageSize
        return (anchorPosition - pageSize / 2).coerceAtLeast(0)
    }
}
