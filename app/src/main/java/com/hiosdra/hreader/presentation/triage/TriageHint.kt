package com.hiosdra.hreader.presentation.triage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.triage.FeedNoise
import com.hiosdra.hreader.core.application.usecase.triage.ArticleTriageUseCase
import com.hiosdra.hreader.presentation.theme.sectionCardColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal const val TRIAGE_HINT_MIN_NOISE = 3
internal const val TRIAGE_HINT_REAPPEAR_AFTER = 5
private const val STATE_SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L

data class TriageHintState(
    val backlog: List<FeedNoise> = emptyList(),
    val dismissed: Map<Long, Int> = emptyMap()
) {
    fun hintFor(feedId: Long?): FeedNoise? {
        val candidates = if (feedId == null) backlog else backlog.filter { it.feedId == feedId }
        return candidates
            .filter { it.count >= TRIAGE_HINT_MIN_NOISE }
            .filter { feed -> dismissed[feed.feedId]?.let { feed.count >= it + TRIAGE_HINT_REAPPEAR_AFTER } ?: true }
            .maxByOrNull { it.count }
    }
}

class TriageHintViewModel(triage: ArticleTriageUseCase) : ViewModel() {
    private val dismissed = MutableStateFlow<Map<Long, Int>>(emptyMap())

    val state: StateFlow<TriageHintState> = combine(triage.observeNoiseBacklog(), dismissed, ::TriageHintState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STATE_SUBSCRIPTION_TIMEOUT_MILLIS), TriageHintState())

    fun dismiss(hint: FeedNoise) {
        dismissed.update { it + (hint.feedId to hint.count) }
    }
}

@Composable
fun TriageHintCard(hint: FeedNoise, onReview: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth(), colors = sectionCardColors()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = pluralStringResource(R.plurals.triage_noise_backlog, hint.count, hint.count, hint.title),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onReview) { Text(stringResource(R.string.triage_review_feed)) }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_dismiss))
            }
        }
    }
}
