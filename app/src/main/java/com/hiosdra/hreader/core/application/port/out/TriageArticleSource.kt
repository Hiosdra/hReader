package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.triage.ArticleTriage
import com.hiosdra.hreader.core.application.triage.TriageCandidate
import com.hiosdra.hreader.core.application.triage.TriageFeed
import com.hiosdra.hreader.core.application.triage.TriageItem
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface TriageArticleSource {
    suspend fun feed(feedId: Long): TriageFeed?
    suspend fun pendingCandidates(
        since: Instant,
        modelId: String,
        limit: Int,
        feedUrl: String? = null
    ): List<TriageCandidate>
    suspend fun keptTitles(feedUrl: String, limit: Int): List<String>
    suspend fun save(results: List<ArticleTriage>)
    suspend fun saveClassified(results: List<ArticleTriage>)
    fun observeFeed(feedId: Long): Flow<List<TriageItem>>
    suspend fun deleteOrphans()
}
