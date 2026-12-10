package com.hiosdra.hreader.presentation.triage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.triage.InterestProgress
import com.hiosdra.hreader.core.application.triage.TriageItem
import com.hiosdra.hreader.core.application.triage.TriageLabel
import com.hiosdra.hreader.core.application.triage.TriageStats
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

sealed interface TriageUndo {
    val id: Long

    data class MarkedRead(override val id: Long, val entryIds: Set<Long>) : TriageUndo
    data class Kept(override val id: Long, val item: TriageItem) : TriageUndo
}

data class TriageUiState(
    val feedTitle: String = "",
    val loaded: Boolean = false,
    val interest: List<TriageItem> = emptyList(),
    val valuable: List<TriageItem> = emptyList(),
    val unsorted: List<TriageItem> = emptyList(),
    val noise: List<TriageItem> = emptyList(),
    val classifying: Boolean = false,
    val message: TriageMessage? = null,
    val undo: TriageUndo? = null,
    val interestProgress: InterestProgress? = null,
    val stats: TriageStats? = null
) {
    val noiseTargets: Set<Long>
        get() = noise.mapTo(mutableSetOf()) { it.entryId }
}

private data class TriageLocalState(
    val feedTitle: String = "",
    val classifying: Boolean = false,
    val message: TriageMessage? = null,
    val undo: TriageUndo? = null,
    val interestProgress: InterestProgress? = null,
    val stats: TriageStats? = null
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
            classifying = state.classifying,
            message = state.message,
            undo = state.undo,
            interestProgress = state.interestProgress,
            stats = state.stats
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
            refreshInsights()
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
            refreshInsights()
        }
    }

    fun keep(item: TriageItem) {
        viewModelScope.launch {
            triage.keep(item)
            history.recordInteraction(item.entryId, ArticleInteraction.KEPT_FROM_NOISE)
            local.update { it.copy(undo = TriageUndo.Kept(System.nanoTime(), item)) }
            refreshInsights()
        }
    }

    fun opened(item: TriageItem) {
        val interaction = when (item.label) {
            TriageLabel.INTEREST -> ArticleInteraction.OPENED_FROM_TRIAGE_INTEREST
            TriageLabel.VALUABLE -> ArticleInteraction.OPENED_FROM_TRIAGE_VALUABLE
            TriageLabel.NOISE -> ArticleInteraction.OPENED_FROM_TRIAGE_NOISE
            null -> return
        }
        history.recordInteraction(item.entryId, interaction)
    }

    fun markNoiseRead() {
        val targets = uiState.value.noiseTargets
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val changed = triage.markRead(targets)
            changed.forEach { history.recordInteraction(it, ArticleInteraction.MARKED_READ_AS_NOISE) }
            if (changed.isNotEmpty()) local.update { it.copy(undo = TriageUndo.MarkedRead(System.nanoTime(), changed)) }
            refreshInsights()
        }
    }

    fun undo() {
        val undo = local.value.undo ?: return
        local.update { it.copy(undo = null) }
        viewModelScope.launch {
            when (undo) {
                is TriageUndo.MarkedRead -> {
                    triage.markUnread(undo.entryIds)
                    undo.entryIds.forEach { history.recordInteraction(it, ArticleInteraction.NOISE_READ_UNDONE) }
                }
                is TriageUndo.Kept -> {
                    triage.restore(undo.item)
                    history.forgetInteraction(undo.item.entryId, ArticleInteraction.KEPT_FROM_NOISE)
                }
            }
            refreshInsights()
        }
    }

    fun dismissUndo(id: Long) {
        local.update { state -> if (state.undo?.id == id) state.copy(undo = null) else state }
    }

    fun dismissMessage() {
        local.update { it.copy(message = null) }
    }

    private suspend fun refreshInsights() {
        runCatchingCancellable { history.awaitPendingWrites() }
        val progress = runCatchingCancellable { triage.interestProgress() }.getOrNull()
        val stats = runCatchingCancellable { triage.stats() }.getOrNull()
        local.update { it.copy(interestProgress = progress, stats = stats) }
    }

    private fun messageFor(result: TriageRunResult): TriageMessage? = when (result) {
        is TriageRunResult.Classified -> TriageMessage.ModelMissing.takeIf { result.modelMissing }
        is TriageRunResult.Failed -> TriageMessage.Failed(result.error.failureDetail())
    }

    private fun Throwable.failureDetail(): String? =
        (message ?: this::class.simpleName)?.take(MAX_FAILURE_DETAIL_CHARACTERS)
}
