package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.curation.FeedTitleSample
import java.time.Instant

interface CurationArticleSource {
    suspend fun titlesSince(since: Instant, limit: Int): List<FeedTitleSample>
    suspend fun markMatchingUnreadAsRead(feedUrl: String, keywords: List<String>): Int
}
