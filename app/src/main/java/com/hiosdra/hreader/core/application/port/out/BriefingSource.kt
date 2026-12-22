package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.briefing.BriefArticle
import com.hiosdra.hreader.core.application.briefing.ItemKey
import com.hiosdra.hreader.core.application.briefing.Pick
import com.hiosdra.hreader.core.application.briefing.Signal
import java.time.Instant

internal interface BriefingSource {
    suspend fun candidates(
        since: Instant,
        feedId: Long?,
        excluded: Set<ItemKey> = emptySet(),
        setAside: (BriefArticle) -> Boolean = { false }
    ): List<BriefArticle>
    suspend fun signals(since: Instant): List<Signal>
    suspend fun dismissed(since: Instant): Set<ItemKey>
    suspend fun reviewed(since: Instant): Set<ItemKey>
    suspend fun saved(): List<BriefArticle>
    suspend fun save(article: BriefArticle, keep: Boolean)
    suspend fun markRead(ids: Set<Long>): Set<Long>
    suspend fun restoreUnread(ids: Set<Long>)
}

internal fun interface BriefWriter {
    suspend fun summarize(pick: Pick): Result<String>
}
