package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.curation.SuggestedMuteRule
import com.hiosdra.hreader.core.application.curation.TitleForSuggestion

interface CurationAssistant {
    suspend fun suggestMuteRules(
        feedTitle: String,
        titles: List<TitleForSuggestion>
    ): Result<List<SuggestedMuteRule>>

    suspend fun findNoise(
        feedTitle: String,
        numberedArticles: List<String>,
        keptTitles: List<String> = emptyList()
    ): Result<Set<Int>>
}
