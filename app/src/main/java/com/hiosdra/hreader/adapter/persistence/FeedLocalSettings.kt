package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import java.time.Duration
import java.time.Instant

private val STALE_SERVER_STATE_WINDOW: Duration = Duration.ofMinutes(10)

internal fun FeedEntity.withLocalSettings(existing: FeedEntity?, now: Instant = Instant.now()): FeedEntity {
    if (existing == null) return this
    val mode = existing.contentModeAfterSync(contentMode, now)
    return copy(
        preloadAiOverview = existing.preloadAiOverview,
        autoMarkRead = existing.autoMarkRead,
        preloadAiArticleSummary = existing.preloadAiArticleSummary,
        contentMode = mode,
        crawlerChangedAt = existing.crawlerChangedAtFor(mode, now)
    )
}

internal fun FeedEntity.crawlerChangedAtFor(mode: FeedContentMode?, now: Instant): Instant? =
    if (contentMode != null && contentMode.usesCrawler() != mode.usesCrawler()) now else crawlerChangedAt

internal fun FeedContentMode?.usesCrawler(): Boolean = this == FeedContentMode.FULL_ARTICLE

private fun FeedEntity.contentModeAfterSync(incoming: FeedContentMode?, now: Instant): FeedContentMode? {
    val changedRecently = crawlerChangedAt?.plus(STALE_SERVER_STATE_WINDOW)?.isAfter(now) == true
    return when {
        incoming == null || contentMode == null -> incoming ?: contentMode
        incoming.usesCrawler() == contentMode.usesCrawler() || changedRecently -> contentMode
        else -> incoming
    }
}
