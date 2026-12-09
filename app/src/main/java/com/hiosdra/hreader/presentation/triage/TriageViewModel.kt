package com.hiosdra.hreader.presentation.triage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.triage.TriageItem
import com.hiosdra.hreader.core.application.triage.TriageLabel
import com.hiosdra.hreader.core.application.usecase.history.ReadingHistoryUseCase
import com.hiosdra.hreader.core.application.usecase.triage.ArticleTriageUseCase
import com.hiosdra.hreader.core.application.usecase.triage.TriageRunResult
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val STATE_SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L
private const val MAX_FAILURE_DETAIL_CHARACTERS = 200
private const val PROMPTS_PER_SCREEN_RUN = 4

sealed interface TriageMessage {
    data object ModelMissing : TriageMessage
    data class Failed(val detail: String?) : TriageMessage
}

data class TriageUndo(val id: Long, val entryIds: Set<Long>)

data class TriageUiState(
    val feedTitle: String = "",
    val loaded: Boolean = false,
    val interest: List<TriageItem> = emptyList(),
    val valuable: List<TriageItem> = emptyList(),
    val unsorted: List<TriageItem> = emptyList(),
    val noise: List<TriageItem> = emptyList(),
    val kept: Set<Long> = emptySet(),
    val classifying: Boolean = false,
    val message: TriageMessage? = null,
    val undo: TriageUndo? = null
) {
    val noiseTargets: Set<Long>
        get() = noise.mapTo(mutableSetOf()) { it.entryId } - kept
}

private data class TriageLocalState(
    val feedTitle: String = "",
    val kept: Set<Long> = emptySet(),
    val classifying: Boolean = false,
    val message: TriageMessage? = null,
    val undo: TriageUndo? = null
)

class TriageViewModel(
    private val feedId: Long,
    private val triage: ArticleTriageUseCase,
    private val history: ReadingHistoryUseCase
) : ViewModel() {
    private val local = MutableStateFlow(TriageLocalState())
    private val items = triage.observeFeed(feedId)

    val uiState: StateFlow<TriageUiState> = combine(items, local) { all, state ->
        val byLabel = all.groupBy { it.label }
        TriageUiState(
            feedTitle = state.feedTitle,
            loaded = true,
            interest = byLabel[TriageLabel.INTEREST].orEmpty().sortedByDescending { it.interestScore ?: 0f },
            valuable = byLabel[TriageLabel.VALUABLE].orEmpty(),
            unsorted = byLabel[null].orEmpty(),
            noise = byLabel[TriageLabel.NOISE].orEmpty(),
            kept = state.kept,
            classifying = state.classifying,
            message = state.message,
            undo = state.undo
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STATE_SUBSCRIPTION_TIMEOUT_MILLIS),
        initialValue = TriageUiState()
    )

    init {
        viewModelScope.launch {
            val feed = triage.feed(feedId) ?: return@launch
            local.update { it.copy(feedTitle = feed.title) }
            if (items.first().any { it.label == null }) classify()
        }
    }

    fun classify() {
        if (local.value.classifying) return
        local.update { it.copy(classifying = true, message = null) }
        viewModelScope.launch {
            val feedUrl = triage.feed(feedId)?.feedUrl
            val message = if (feedUrl == null) {
                null
            } else {
                runCatchingCancellable { triage.classifyPending(feedUrl, PROMPTS_PER_SCREEN_RUN) }
                    .fold(onSuccess = ::messageFor, onFailure = { TriageMessage.Failed(it.failureDetail()) })
            }
            local.update { it.copy(classifying = false, message = message) }
        }
    }

    fun toggleKeep(entryId: Long) {
        local.update { state ->
            state.copy(kept = if (entryId in state.kept) state.kept - entryId else state.kept + entryId)
        }
    }

    fun markNoiseRead() {
        val targets = uiState.value.noiseTargets
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val changed = triage.markRead(targets)
            changed.forEach { history.recordInteraction(it, ArticleInteraction.MARKED_READ_AS_NOISE) }
            if (changed.isNotEmpty()) local.update { it.copy(undo = TriageUndo(System.nanoTime(), changed)) }
        }
    }

    fun undo() {
        val undo = local.value.undo ?: return
        local.update { it.copy(undo = null) }
        viewModelScope.launch {
            triage.markUnread(undo.entryIds)
            undo.entryIds.forEach { history.recordInteraction(it, ArticleInteraction.MARKED_UNREAD) }
        }
    }

    fun dismissUndo(id: Long) {
        local.update { state -> if (state.undo?.id == id) state.copy(undo = null) else state }
    }

    fun dismissMessage() {
        local.update { it.copy(message = null) }
    }

    private fun messageFor(result: TriageRunResult): TriageMessage? = when (result) {
        is TriageRunResult.Classified -> TriageMessage.ModelMissing.takeIf { result.modelMissing }
        is TriageRunResult.Failed -> TriageMessage.Failed(result.error.failureDetail())
    }

    private fun Throwable.failureDetail(): String? =
        (message ?: this::class.simpleName)?.take(MAX_FAILURE_DETAIL_CHARACTERS)
}
