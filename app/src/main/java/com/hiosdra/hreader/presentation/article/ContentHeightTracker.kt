package com.hiosdra.hreader.presentation.article

import kotlin.math.abs

internal data class ContentHeightUpdate(
    val heightPx: Int,
    val settled: Boolean
)

internal class ContentHeightTracker(private val tolerancePx: Int = 0) {
    var layoutReady = false
    private var reported: ContentHeightUpdate? = null

    fun update(heightPx: Int): ContentHeightUpdate? {
        if (heightPx <= 0) return null
        val previous = reported
        if (
            previous != null &&
            previous.settled == layoutReady &&
            abs(heightPx - previous.heightPx) <= tolerancePx
        ) return null
        return ContentHeightUpdate(heightPx, layoutReady).also { reported = it }
    }

    fun isLatest(update: ContentHeightUpdate): Boolean = reported === update
}
