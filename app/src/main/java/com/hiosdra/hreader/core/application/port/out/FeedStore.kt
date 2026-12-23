package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.domain.model.FeedContentAssessment
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import com.hiosdra.hreader.core.domain.model.DiscoveredFeed
import com.hiosdra.hreader.core.domain.model.Feed
import com.hiosdra.hreader.core.application.feeds.OpmlImportResult
import kotlinx.coroutines.flow.Flow

interface FeedStore {
    suspend fun getCachedFeeds(): List<Feed>
    suspend fun getCachedUnreadCounts(): Map<Long, Int>
    fun observeUnreadCounts(): Flow<Map<Long, Int>>
    suspend fun refreshFeeds(): List<Feed>
    suspend fun getUnreadCounts(): Map<Long, Int>
    suspend fun createFeed(url: String)
    suspend fun discoverFeeds(url: String): List<DiscoveredFeed>
    suspend fun verifyConnection(): Int
    suspend fun deleteFeed(feedId: Long)
    suspend fun renameFeed(feedId: Long, title: String)
    suspend fun setAiOverviewPreloading(feedId: Long, enabled: Boolean)
    suspend fun setAiArticleSummaryPreloading(feedId: Long, enabled: Boolean)
    suspend fun setAutoMarkRead(feedId: Long, enabled: Boolean)
    suspend fun setContentMode(feedId: Long, mode: FeedContentMode)
    suspend fun assessContent(feedId: Long): FeedContentAssessment?
    suspend fun exportOpml(title: String): String
    suspend fun importOpml(xml: String): OpmlImportResult
}
