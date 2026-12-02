package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.curation.FeedTitleSample
import com.hiosdra.hreader.core.application.curation.FeedVolume
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface CurationArticleSource {
    suspend fun titlesSince(since: Instant, limit: Int): List<FeedTitleSample>
    suspend fun titlesPublishedBetween(start: Instant, end: Instant, limit: Int): List<FeedTitleSample>
    suspend fun feedVolumesSince(since: Instant): List<FeedVolume>
    suspend fun markMatchingUnreadAsRead(feedUrl: String, keywords: List<String>): Int
    fun observeUnread(entryIds: Collection<Long>): Flow<Set<Long>>
    suspend fun markRead(entryIds: Collection<Long>): Set<Long>
    suspend fun markUnread(entryIds: Collection<Long>)
}
