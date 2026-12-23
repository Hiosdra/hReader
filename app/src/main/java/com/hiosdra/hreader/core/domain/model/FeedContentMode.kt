package com.hiosdra.hreader.core.domain.model

enum class FeedContentMode {
    AUTOMATIC,
    FULL_ARTICLE,
    FEED_ONLY
}

enum class FeedContentFinding {
    TEASER,
    COMPLETE,
    PICTURES
}

data class FeedContentAssessment(
    val finding: FeedContentFinding,
    val sampleCount: Int,
    val feedSharePercent: Int
) {
    val recommendedMode: FeedContentMode
        get() = if (finding == FeedContentFinding.TEASER) FeedContentMode.FULL_ARTICLE else FeedContentMode.FEED_ONLY
}
