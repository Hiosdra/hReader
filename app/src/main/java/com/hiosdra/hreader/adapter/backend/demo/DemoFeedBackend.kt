package com.hiosdra.hreader.adapter.backend.demo

import android.content.SharedPreferences
import androidx.core.content.edit
import com.hiosdra.hreader.core.application.port.out.EntriesPage
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.story.StoryLink
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import com.hiosdra.hreader.core.domain.model.DiscoveredFeed
import com.hiosdra.hreader.core.domain.model.Feed
import java.time.Clock
import java.time.Instant

internal class DemoFeedBackend(
    private val state: SharedPreferences,
    private val clock: Clock
) : FeedBackend {
    override val reportsReadChanges = false

    suspend fun reset() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        check(state.edit().clear().commit())
    }

    private fun feeds() = demoFeeds.filterNot { state.getBoolean("hidden-${it.id}", false) }
        .map { it.copy(title = state.getString("title-${it.id}", null) ?: it.title) }

    private data class Issue(val index: Int, val feed: Feed, val published: Instant, val read: Boolean) {
        fun entry() = demoEntry(index, feed, published, read)
    }

    private fun issues(): Sequence<Issue> {
        val feeds = feeds().associateBy { it.id }
        val start = Instant.ofEpochSecond(state.getLong("start", clock.instant().epochSecond))
        return (state.getInt("latest", 90) downTo 1).asSequence().mapNotNull { index ->
            val feed = feeds[(index - 1) % demoFeeds.size + 1L] ?: return@mapNotNull null
            val published = if (index > 90) {
                Instant.ofEpochSecond(state.getLong("published-$index", start.epochSecond))
            } else {
                start.minusSeconds((90 - index) * 1800L)
            }
            Issue(index, feed, published, state.getBoolean("read-$index", false))
        }
    }

    override suspend fun getUnreadEntries(limit: Int, cursor: String?): EntriesPage {
        if (cursor == null) {
            val now = clock.instant().epochSecond
            val next = (state.getInt("latest", 89) + 1).coerceAtMost(100)
            state.edit {
                if (!state.contains("start")) putLong("start", now)
                if (next > 90 && !state.contains("published-$next")) putLong("published-$next", now)
                putInt("latest", next)
            }
        }
        return issues().filterNot { it.read }.page(limit, cursor)
    }

    override suspend fun getEntriesChangedAfter(changedAfter: Instant, limit: Int, cursor: String?) =
        issues().filter { it.published > changedAfter }.page(limit, cursor)

    override suspend fun getRecentEntries(limit: Int, cursor: String?) = issues().page(limit, cursor)

    private fun Sequence<Issue>.page(limit: Int, cursor: String?): EntriesPage {
        require(limit > 0)
        val offset = cursor?.toInt() ?: 0
        val remaining = drop(offset).iterator()
        val page = buildList {
            while (size < limit && remaining.hasNext()) add(remaining.next().entry())
        }
        return EntriesPage(page, if (remaining.hasNext()) (offset + page.size).toString() else null)
    }

    override suspend fun getFeeds() = feeds()

    override suspend fun getUnreadCounts() = issues().filterNot { it.read }
        .groupingBy { it.feed.id }.eachCount()

    override suspend fun updateEntriesStatus(entryIds: List<Long>, status: ArticleStatus) {
        state.edit { entryIds.forEach { putBoolean("read-$it", status == ArticleStatus.READ) } }
    }

    override suspend fun fetchFullContent(entryId: Long, articleUrl: String?) =
        issues().firstOrNull { it.index.toLong() == entryId }?.entry()?.content

    override suspend fun renameFeed(feedId: Long, title: String) = state.edit { putString("title-$feedId", title) }

    override suspend fun deleteFeed(feedId: Long) = state.edit { putBoolean("hidden-$feedId", true) }

    override suspend fun discoverFeeds(url: String) = demoFeeds.filter { it.feedUrl == url || it.siteUrl == url.trimEnd('/') }
        .map { DiscoveredFeed(it.feedUrl, it.title, "rss") }

    override suspend fun createFeed(feedUrl: String) {
        val feed = requireNotNull(demoFeeds.firstOrNull { it.feedUrl == feedUrl })
        state.edit { remove("hidden-${feed.id}") }
    }

    override suspend fun setFullContentFetching(feedId: Long, enabled: Boolean) = Unit
    override suspend fun getFeedIconSources() = emptyMap<Long, String>()
    override suspend fun fetchFeedIcon(source: String): ByteArray? = null
    override suspend fun verifyConnection() = feeds().size

    suspend fun linkStories(store: StoryStore) {
        val links = issues().filter { it.feed.id == 9L || it.feed.id == 10L }
            .map { it.index.toLong() }
            .groupBy { (it - 1) / demoFeeds.size }
            .values.filter { it.size == 2 }
            .flatMap { pair -> pair.map { StoryLink(it, pair.first(), 1f) } }
        store.replaceLinks((1L..100L).toList(), links)
    }
}
