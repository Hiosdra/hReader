package com.hiosdra.hreader.presentation.digest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.core.application.ai.GemmaModelNotInstalledException
import com.hiosdra.hreader.core.application.curation.DailyDigest
import com.hiosdra.hreader.core.application.curation.DigestTopic
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.usecase.curation.CurationRunResult
import com.hiosdra.hreader.core.application.usecase.curation.DailyDigestUseCase
import com.hiosdra.hreader.core.application.usecase.history.ReadingHistoryUseCase
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

private const val STATE_SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L
private const val MAX_FAILURE_DETAIL_CHARACTERS = 200

sealed interface DigestMessage {
    data object NotEnoughArticles : DigestMessage
    data object ModelMissing : DigestMessage
    data class Failed(val detail: String?) : DigestMessage
}

data class DigestUndo(
    val id: Long,
    val entryIds: Set<Long>,
    val reopensReview: Boolean
)

data class DigestUiState(
    val date: LocalDate,
    val loaded: Boolean = false,
    val digest: DailyDigest? = null,
    val unread: Set<Long> = emptySet(),
    val kept: Set<Long> = emptySet(),
    val newArticleCount: Int = 0,
    val generating: Boolean = false,
    val message: DigestMessage? = null,
    val undo: DigestUndo? = null
) {
    val reviewTargets: Set<Long>
        get() = digest?.topicEntryIds.orEmpty().filterTo(mutableSetOf(), ::isTarget)

    fun topicTargets(topic: DigestTopic): Set<Long> = topic.articles.map { it.entryId }.filterTo(mutableSetOf(), ::isTarget)

    private fun isTarget(entryId: Long): Boolean = entryId in unread && entryId !in kept
}

private data class DigestLocalState(
    val kept: Set<Long> = emptySet(),
    val newArticleCount: Int = 0,
    val generating: Boolean = false,
    val message: DigestMessage? = null,
    val undo: DigestUndo? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class DigestViewModel(
    private val date: LocalDate,
    private val digests: DailyDigestUseCase,
    private val history: ReadingHistoryUseCase
) : ViewModel() {
    private val local = MutableStateFlow(DigestLocalState())
    private val digest = digests.observeDigest(date)
    private val unread = digest
        .map { it?.entryIds.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest(digests::observeUnread)

    val uiState: StateFlow<DigestUiState> = combine(digest, unread, local) { current, unreadIds, state ->
        DigestUiState(
            date = date,
            loaded = true,
            digest = current,
            unread = unreadIds,
            kept = state.kept,
            newArticleCount = state.newArticleCount,
            generating = state.generating,
            message = state.message,
            undo = state.undo
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STATE_SUBSCRIPTION_TIMEOUT_MILLIS),
        initialValue = DigestUiState(date)
    )

    init {
        refreshNewArticleCount()
    }

    fun generate() {
        if (local.value.generating) return
        local.update { it.copy(generating = true, message = null) }
        viewModelScope.launch {
            val message = runCatchingCancellable { digests.write(date) }
                .fold(onSuccess = ::messageFor, onFailure = { DigestMessage.Failed(it.failureDetail()) })
            local.update { it.copy(generating = false, message = message) }
            refreshNewArticleCount()
        }
    }

    fun toggleKeep(entryId: Long) {
        local.update { state ->
            state.copy(kept = if (entryId in state.kept) state.kept - entryId else state.kept + entryId)
        }
    }

    fun markTopicRead(topic: DigestTopic) = markRead(uiState.value.topicTargets(topic), finishesReview = false)

    fun finishReview() = markRead(uiState.value.reviewTargets, finishesReview = true)

    fun undo() {
        val undo = local.value.undo ?: return
        local.update { it.copy(undo = null) }
        viewModelScope.launch {
            digests.undoMarkRead(date, undo.entryIds, reopen = undo.reopensReview)
            undo.entryIds.forEach { history.recordInteraction(it, ArticleInteraction.MARKED_UNREAD) }
        }
    }

    fun dismissUndo(id: Long) {
        local.update { state -> if (state.undo?.id == id) state.copy(undo = null) else state }
    }

    fun dismissMessage() {
        local.update { it.copy(message = null) }
    }

    private fun markRead(targets: Set<Long>, finishesReview: Boolean) {
        val wasReviewed = uiState.value.digest?.reviewedAt != null
        viewModelScope.launch {
            val changed = digests.markTopicsRead(date, targets, markReviewed = finishesReview)
            changed.forEach { history.recordInteraction(it, ArticleInteraction.MARKED_READ_FROM_DIGEST) }
            val reopensReview = finishesReview && !wasReviewed
            if (changed.isEmpty() && !reopensReview) return@launch
            local.update { it.copy(undo = DigestUndo(System.nanoTime(), changed, reopensReview)) }
        }
    }

    private fun refreshNewArticleCount() {
        viewModelScope.launch {
            runCatchingCancellable { digests.day(date).newArticleCount }
                .onSuccess { count -> local.update { it.copy(newArticleCount = count) } }
        }
    }

    private fun messageFor(result: CurationRunResult): DigestMessage? = when (result) {
        is CurationRunResult.Completed -> null
        CurationRunResult.NotEnoughArticles -> DigestMessage.NotEnoughArticles
        is CurationRunResult.Failed -> if (result.error is GemmaModelNotInstalledException) {
            DigestMessage.ModelMissing
        } else {
            DigestMessage.Failed(result.error.failureDetail())
        }
    }

    private fun Throwable.failureDetail(): String? =
        (message ?: this::class.simpleName)?.take(MAX_FAILURE_DETAIL_CHARACTERS)
}
