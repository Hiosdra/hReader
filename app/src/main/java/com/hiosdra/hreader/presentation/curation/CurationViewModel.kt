package com.hiosdra.hreader.presentation.curation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.core.application.ai.GemmaModelNotInstalledException
import com.hiosdra.hreader.core.application.curation.CurationState
import com.hiosdra.hreader.core.application.usecase.curation.CurationRunResult
import com.hiosdra.hreader.core.application.usecase.curation.CurationUseCase
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val STATE_SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L
private const val MAX_FAILURE_DETAIL_CHARACTERS = 200

enum class CurationTask {
    DIGEST,
    SUGGESTIONS
}

sealed interface CurationMessage {
    data object DigestReady : CurationMessage
    data class SuggestionsReady(val pending: Int) : CurationMessage
    data object NotEnoughArticles : CurationMessage
    data object ModelMissing : CurationMessage
    data class Failed(val detail: String?) : CurationMessage
    data class RuleAccepted(val mutedArticles: Int) : CurationMessage
}

data class CurationUiState(
    val curation: CurationState = CurationState(),
    val runningTask: CurationTask? = null,
    val message: CurationMessage? = null
)

class CurationViewModel(
    private val curation: CurationUseCase
) : ViewModel() {
    private val runningTask = MutableStateFlow<CurationTask?>(null)
    private val message = MutableStateFlow<CurationMessage?>(null)

    val uiState: StateFlow<CurationUiState> = combine(
        curation.observe(),
        runningTask,
        message
    ) { state, task, currentMessage ->
        CurationUiState(state, task, currentMessage)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STATE_SUBSCRIPTION_TIMEOUT_MILLIS),
        initialValue = CurationUiState()
    )

    fun writeDigest() = run(CurationTask.DIGEST) {
        curation.writeDailyDigest().toMessage { CurationMessage.DigestReady }
    }

    fun suggestRules() = run(CurationTask.SUGGESTIONS) {
        curation.suggestMuteRules().toMessage { CurationMessage.SuggestionsReady(it.count) }
    }

    fun acceptProposal(proposalId: String) {
        viewModelScope.launch {
            message.value = runCatchingCancellable { curation.acceptProposal(proposalId) }
                .fold({ CurationMessage.RuleAccepted(it) }, { CurationMessage.Failed(it.failureDetail()) })
        }
    }

    fun rejectProposal(proposalId: String) = curation.rejectProposal(proposalId)

    fun removeRule(ruleId: String) = curation.removeRule(ruleId)

    fun dismissMessage() {
        message.value = null
    }

    private fun run(task: CurationTask, block: suspend () -> CurationMessage) {
        if (runningTask.value != null) return
        runningTask.value = task
        message.value = null
        viewModelScope.launch {
            try {
                message.value = runCatchingCancellable { block() }
                    .getOrElse { CurationMessage.Failed(it.failureDetail()) }
            } finally {
                runningTask.value = null
            }
        }
    }

    private fun CurationRunResult.toMessage(
        completed: (CurationRunResult.Completed) -> CurationMessage
    ): CurationMessage = when (this) {
        is CurationRunResult.Completed -> completed(this)
        CurationRunResult.NotEnoughArticles -> CurationMessage.NotEnoughArticles
        is CurationRunResult.Failed -> if (error is GemmaModelNotInstalledException) {
            CurationMessage.ModelMissing
        } else {
            CurationMessage.Failed(error.failureDetail())
        }
    }

    private fun Throwable.failureDetail(): String? =
        (message ?: this::class.simpleName)?.take(MAX_FAILURE_DETAIL_CHARACTERS)
}
