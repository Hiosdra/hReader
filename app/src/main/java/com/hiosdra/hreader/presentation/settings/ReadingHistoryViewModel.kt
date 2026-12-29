package com.hiosdra.hreader.presentation.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.core.application.history.ReadingHistorySummary
import com.hiosdra.hreader.core.application.usecase.history.ReadingHistoryUseCase
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val STATE_SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L

enum class ReadingHistoryOperationStatus {
    IDLE,
    EXPORTED,
    EXPORT_FAILED,
    IMPORTED,
    IMPORT_FAILED,
    CLEARED,
    CLEAR_FAILED
}

data class ReadingHistoryUiState(
    val enabled: Boolean,
    val summary: ReadingHistorySummary = ReadingHistorySummary(),
    val isBusy: Boolean = false,
    val status: ReadingHistoryOperationStatus = ReadingHistoryOperationStatus.IDLE
)

class ReadingHistoryViewModel(
    private val history: ReadingHistoryUseCase
) : ViewModel() {
    private val operation = MutableStateFlow(OperationState())

    val uiState: StateFlow<ReadingHistoryUiState> = combine(
        history.observeEnabled(),
        history.observeSummary(),
        operation
    ) { enabled, summary, current ->
        ReadingHistoryUiState(
            enabled = enabled,
            summary = summary,
            isBusy = current.isBusy,
            status = current.status
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STATE_SUBSCRIPTION_TIMEOUT_MILLIS),
        initialValue = ReadingHistoryUiState(enabled = history.isEnabled())
    )

    fun setEnabled(enabled: Boolean) {
        history.setEnabled(enabled)
    }

    fun exportTo(write: suspend (String) -> Boolean) = runOperation(
        succeeded = ReadingHistoryOperationStatus.EXPORTED,
        failed = ReadingHistoryOperationStatus.EXPORT_FAILED
    ) {
        write(history.exportJson())
    }

    fun importFrom(read: suspend () -> String?) = runOperation(
        succeeded = ReadingHistoryOperationStatus.IMPORTED,
        failed = ReadingHistoryOperationStatus.IMPORT_FAILED
    ) {
        val json = read() ?: return@runOperation false
        history.importJson(json)
        true
    }

    fun clear() = runOperation(
        succeeded = ReadingHistoryOperationStatus.CLEARED,
        failed = ReadingHistoryOperationStatus.CLEAR_FAILED
    ) {
        history.clear()
        true
    }

    private fun runOperation(
        succeeded: ReadingHistoryOperationStatus,
        failed: ReadingHistoryOperationStatus,
        block: suspend () -> Boolean
    ) {
        if (operation.value.isBusy) return
        operation.update { OperationState(isBusy = true) }
        viewModelScope.launch {
            val completed = runCatchingCancellable { block() }
                .onFailure { Log.w(TAG, "Reading history operation failed", it) }
                .getOrDefault(false)
            operation.value = OperationState(status = if (completed) succeeded else failed)
        }
    }

    private data class OperationState(
        val isBusy: Boolean = false,
        val status: ReadingHistoryOperationStatus = ReadingHistoryOperationStatus.IDLE
    )

    private companion object {
        const val TAG = "ReadingHistoryViewModel"
    }
}
