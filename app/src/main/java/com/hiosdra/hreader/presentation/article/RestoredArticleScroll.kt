package com.hiosdra.hreader.presentation.article

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlin.math.abs

private const val UNTOUCHED_TOLERANCE_PX = 4

internal interface ArticleScrollTarget {
    val offset: Int
    val maxOffset: Int
    val canRestore: Boolean
    val isScrollInProgress: Boolean

    suspend fun scrollTo(offset: Int)
}

internal class ComposeArticleScrollTarget(private val scrollState: ScrollState) : ArticleScrollTarget {
    override val offset get() = scrollState.value
    override val maxOffset get() = scrollState.maxValue
    override val canRestore get() = scrollState.value == 0 && !scrollState.isScrollInProgress
    override val isScrollInProgress get() = scrollState.isScrollInProgress

    override suspend fun scrollTo(offset: Int) {
        scrollState.scrollTo(offset)
    }
}

internal class WebViewArticleScrollTarget(
    private val currentOffset: () -> Int,
    private val currentMaxOffset: () -> Int,
    private val onScrollTo: (Int) -> Unit
) : ArticleScrollTarget {
    override val offset get() = currentOffset()
    override val maxOffset get() = currentMaxOffset()
    override val canRestore = true
    override val isScrollInProgress = false

    override suspend fun scrollTo(offset: Int) = onScrollTo(offset)
}

internal class RestoredArticleScroll(private val target: ArticleScrollTarget) {
    private data class Restored(val progress: Float, val offset: Int, val previousOffset: Int)

    private var restored by mutableStateOf<Restored?>(null)

    val progress: Float
        get() = restored?.takeIf(::isUntouched)?.progress
            ?: articleScrollProgress(target.offset, target.maxOffset)

    suspend fun restore(progress: Float) {
        val maxOffset = snapshotFlow { target.maxOffset }.first { it > 0 }
        if (target.canRestore) scrollTo(progress, maxOffset)
    }

    suspend fun followContentHeight() {
        snapshotFlow { target.maxOffset to target.offset }.collect { (maxOffset, offset) ->
            val current = restored ?: return@collect
            if (target.isScrollInProgress) {
                restored = null
                return@collect
            }
            if (!isUntouched(current)) {
                if (offset != current.previousOffset) restored = null
                return@collect
            }
            if (articleScrollOffset(current.progress, maxOffset) != current.offset) {
                scrollTo(current.progress, maxOffset)
            }
        }
    }

    private suspend fun scrollTo(progress: Float, maxOffset: Int) {
        val previousOffset = target.offset
        val offset = articleScrollOffset(progress, maxOffset)
        target.scrollTo(offset)
        restored = Restored(progress, offset, previousOffset)
    }

    private fun isUntouched(position: Restored): Boolean =
        abs(target.offset - position.offset.coerceAtMost(target.maxOffset)) <= UNTOUCHED_TOLERANCE_PX
}
