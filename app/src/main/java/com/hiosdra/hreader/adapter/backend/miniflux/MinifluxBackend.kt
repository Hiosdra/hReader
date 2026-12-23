package com.hiosdra.hreader.adapter.backend.miniflux

import com.hiosdra.hreader.core.domain.model.FeedContentMode
import com.hiosdra.hreader.core.application.exception.IncompleteSyncException
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import com.hiosdra.hreader.core.domain.model.DiscoveredFeed
import com.hiosdra.hreader.core.domain.model.Enclosure
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.core.domain.model.Feed
import com.hiosdra.hreader.core.application.port.out.EntriesPage
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.adapter.backend.miniflux.dto.CreateFeedRequest
import com.hiosdra.hreader.adapter.backend.miniflux.dto.DiscoverRequest
import com.hiosdra.hreader.adapter.backend.miniflux.dto.DiscoverResponse
import com.hiosdra.hreader.adapter.backend.miniflux.dto.MinifluxEnclosure
import com.hiosdra.hreader.adapter.backend.miniflux.dto.MinifluxEntriesResponse
import com.hiosdra.hreader.adapter.backend.miniflux.dto.MinifluxEntry
import com.hiosdra.hreader.adapter.backend.miniflux.dto.MinifluxFeed
import com.hiosdra.hreader.adapter.backend.miniflux.dto.UpdateEntriesStatusRequest
import com.hiosdra.hreader.adapter.backend.miniflux.dto.UpdateFeedRequest
import com.hiosdra.hreader.adapter.backend.common.withRetries
import com.hiosdra.hreader.adapter.backend.common.withCursorRetries
import com.hiosdra.hreader.adapter.backend.common.withFeedFailureMapping
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Base64

private const val UNREAD_STATUS = "unread"
private const val READ_STATUS = "read"
private const val ORDER_ID = "id"
private const val DIRECTION_ASCENDING = "asc"
private const val DIRECTION_DESCENDING = "desc"

private val UNREAD_ONLY = listOf(UNREAD_STATUS)
private val READ_AND_UNREAD = listOf(UNREAD_STATUS, READ_STATUS)

class MinifluxBackend(private val apiService: MinifluxApiService) : FeedBackend {
    override val reportsReadChanges = true

    override suspend fun getUnreadEntries(limit: Int, cursor: String?): EntriesPage =
        fetchEntries(UNREAD_ONLY, changedAfter = null, limit = limit, cursor = cursor)

    override suspend fun getEntriesChangedAfter(
        changedAfter: Instant,
        limit: Int,
        cursor: String?
    ): EntriesPage =
        fetchEntries(READ_AND_UNREAD, changedAfter = changedAfter.epochSecond, limit = limit, cursor = cursor)

    override suspend fun getRecentEntries(limit: Int, cursor: String?): EntriesPage = withCursorRetries(cursor) {
        apiService.getEntries(
            statuses = READ_AND_UNREAD,
            order = ORDER_ID,
            direction = DIRECTION_DESCENDING,
            limit = limit,
            afterEntryId = null,
            changedAfter = null,
            beforeEntryId = cursor.toEntryIdCursor()
        ).toEntriesPage(limit)
    }

    override suspend fun getFeeds(): List<Feed> = withRetries { fetchFeeds() }

    override suspend fun verifyConnection(): Int = withRetries { fetchFeeds().size }

    override suspend fun getUnreadCounts(): Map<Long, Int> = withRetries {
        apiService.getFeedCounters().unreads.mapKeys { it.key.toLong() }
    }

    override suspend fun createFeed(feedUrl: String) = withFeedFailureMapping {
        apiService.createFeed(CreateFeedRequest(feed_url = feedUrl))
        Unit
    }

    override suspend fun deleteFeed(feedId: Long) {
        withRetries { apiService.deleteFeed(feedId) }
    }

    override suspend fun renameFeed(feedId: Long, title: String) {
        withRetries { apiService.updateFeed(feedId, UpdateFeedRequest(title = title)) }
    }

    override suspend fun setFullContentFetching(feedId: Long, enabled: Boolean) {
        withRetries { apiService.updateFeed(feedId, UpdateFeedRequest(crawler = enabled)) }
    }

    override suspend fun discoverFeeds(url: String): List<DiscoveredFeed> = withFeedFailureMapping {
        apiService.discoverFeeds(DiscoverRequest(url)).map { it.toDomain() }
    }

    override suspend fun updateEntriesStatus(entryIds: List<Long>, status: ArticleStatus) {
        if (entryIds.isEmpty()) return
        withRetries { apiService.updateEntriesStatus(UpdateEntriesStatusRequest(entryIds, status.toWire())) }
    }

    override suspend fun fetchFullContent(entryId: Long, articleUrl: String?): String? =
        withRetries { apiService.fetchOriginalContent(entryId).content.takeIf { it.isNotBlank() } }

    override suspend fun getFeedIconSources(): Map<Long, String> = withRetries {
        apiService.getFeeds().mapNotNull { feed ->
            feed.icon?.iconId?.takeIf { it > 0 }?.let { feed.id to it.toString() }
        }.toMap()
    }

    override suspend fun fetchFeedIcon(source: String): ByteArray? = withRetries {
        apiService.getIcon(source.toLong()).data?.let(::decodeIconData)
    }

    private suspend fun fetchFeeds(): List<Feed> = apiService.getFeeds().map { it.toDomain() }

    private suspend fun fetchEntries(
        statuses: List<String>,
        changedAfter: Long?,
        limit: Int,
        cursor: String?
    ): EntriesPage = withCursorRetries(cursor) {
        apiService.getEntries(
            statuses = statuses,
            order = ORDER_ID,
            direction = DIRECTION_ASCENDING,
            limit = limit,
            afterEntryId = cursor.toEntryIdCursor(),
            changedAfter = changedAfter
        ).toEntriesPage(limit)
    }
}

internal fun decodeIconData(data: String): ByteArray? =
    runCatching { Base64.getDecoder().decode(data.substringAfter("base64,", "").trim()) }
        .getOrNull()
        ?.takeIf { it.isNotEmpty() }

private fun ArticleStatus.toWire(): String = when (this) {
    ArticleStatus.READ -> READ_STATUS
    ArticleStatus.UNREAD -> UNREAD_STATUS
}

private fun String?.toArticleStatus(): ArticleStatus =
    if (this == READ_STATUS) ArticleStatus.READ else ArticleStatus.UNREAD

internal fun String?.toEntryIdCursor(): Long? = this?.toLongOrNull()

internal fun MinifluxEntriesResponse.toEntriesPage(limit: Int): EntriesPage {
    if (entries.isEmpty() && total > 0) {
        throw IncompleteSyncException("Miniflux returned an empty page with outstanding entries")
    }
    return EntriesPage(
        entries = entries.map { it.toDomain() },
        cursor = entries.lastOrNull()?.id?.toString()?.takeIf { entries.size >= limit || entries.size < total }
    )
}

internal fun MinifluxEntry.toDomain(): Entry = Entry(
    id = id,
    title = title.orEmpty(),
    author = author?.takeIf { it.isNotBlank() },
    url = url.orEmpty(),
    publishedAt = publishedAt.toInstant(),
    content = content,
    feed = feed.toDomain(),
    readingTime = readingTime,
    enclosures = enclosures.mapNotNull { it.toDomain() },
    status = status.toArticleStatus()
)

private fun MinifluxFeed?.toDomain(): Feed = Feed(
    id = this?.id ?: 0L,
    title = this?.title.orEmpty(),
    siteUrl = this?.siteUrl?.takeIf { it.isNotBlank() },
    feedUrl = this?.feedUrl.orEmpty(),
    contentMode = this?.crawler?.let { if (it) FeedContentMode.FULL_ARTICLE else FeedContentMode.AUTOMATIC }
)

private fun MinifluxEnclosure.toDomain(): Enclosure? {
    val link = url?.takeIf { it.isNotBlank() } ?: return null
    return Enclosure(url = link, mimeType = mimeType)
}

private fun String?.toInstant(): Instant {
    if (this.isNullOrBlank()) return Instant.EPOCH
    return runCatching { OffsetDateTime.parse(this).toInstant() }
        .recoverCatching { Instant.parse(this) }
        .getOrDefault(Instant.EPOCH)
}

private fun DiscoverResponse.toDomain(): DiscoveredFeed =
    DiscoveredFeed(url = url, title = title, type = type)
