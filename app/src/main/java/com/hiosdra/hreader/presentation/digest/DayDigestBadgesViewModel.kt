package com.hiosdra.hreader.presentation.digest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.core.application.usecase.curation.DailyDigestUseCase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

private const val STATE_SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L
private const val DIGEST_WINDOW_DAYS = 7L
private const val MIN_LOADED_ARTICLES_TO_OFFER_DIGEST = 10

sealed interface DayDigestChip {
    data class Topics(val count: Int) : DayDigestChip
    data object Reviewed : DayDigestChip
    data object Create : DayDigestChip
}

data class DayDigestOverview(
    val today: LocalDate = LocalDate.MIN,
    val topicCounts: Map<LocalDate, Int> = emptyMap(),
    val reviewedDates: Set<LocalDate> = emptySet()
) {
    fun chipFor(date: LocalDate, loadedArticles: Int): DayDigestChip? {
        if (date in reviewedDates) return DayDigestChip.Reviewed
        topicCounts[date]?.let { return DayDigestChip.Topics(it) }
        val withinWindow = !date.isAfter(today) && date.isAfter(today.minusDays(DIGEST_WINDOW_DAYS))
        return DayDigestChip.Create.takeIf { withinWindow && loadedArticles >= MIN_LOADED_ARTICLES_TO_OFFER_DIGEST }
    }
}

class DayDigestBadgesViewModel(
    digests: DailyDigestUseCase
) : ViewModel() {
    val overview: StateFlow<DayDigestOverview> = digests.observeDigests()
        .map { list ->
            DayDigestOverview(
                today = digests.today(),
                topicCounts = list.associate { it.date to it.topics.size },
                reviewedDates = list.filter { it.reviewedAt != null }.mapTo(mutableSetOf()) { it.date }
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STATE_SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = DayDigestOverview()
        )
}
