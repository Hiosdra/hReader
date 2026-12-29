package com.hiosdra.hreader.adapter.persistence

import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.InvalidationTracker
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleListItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

internal class ArticleListPagingSource(
    private val invalidationTracker: InvalidationTracker?,
    private val observerScope: CoroutineScope,
    private val tables: Array<String>,
    private val loadPage: suspend (limit: Int, offset: Int) -> List<ArticleListItem>
) : PagingSource<Int, ArticleListItem>() {
    private val trackingStarted = AtomicBoolean(false)
    private val trackingReady = CompletableDeferred<Unit>()
    @Volatile
    private var invalidationJob: Job? = null

    init {
        registerInvalidatedCallback {
            invalidationJob?.cancel()
            trackingReady.complete(Unit)
        }
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ArticleListItem> {
        ensureTrackingStarted()
        trackingReady.await()
        if (invalid) return LoadResult.Invalid()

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

    private fun ensureTrackingStarted() {
        val tracker = invalidationTracker
        if (tracker == null || invalid) {
            trackingReady.complete(Unit)
            return
        }
        if (!trackingStarted.compareAndSet(false, true)) return
        val job = observerScope.launch(Dispatchers.IO) {
            try {
                var baselineCaptured = false
                tracker.createFlow(*tables, emitInitialState = true).collect {
                    if (!baselineCaptured) {
                        baselineCaptured = true
                        trackingReady.complete(Unit)
                        return@collect
                    }
                    invalidate()
                    throw CancellationException("PagingSource invalidated")
                }
            } finally {
                trackingReady.complete(Unit)
            }
        }
        invalidationJob = job
        if (invalid) job.cancel()
    }
}
