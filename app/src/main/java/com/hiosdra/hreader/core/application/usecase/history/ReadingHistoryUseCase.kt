package com.hiosdra.hreader.core.application.usecase.history

import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.history.ReadingHistorySummary
import com.hiosdra.hreader.core.application.history.ReadingSession
import com.hiosdra.hreader.core.application.history.ReadingSessionTracker
import com.hiosdra.hreader.core.application.history.readingHistoryRetentionCutoff
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryPreferences
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryStore
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant

class ReadingHistoryUseCase(
    private val store: ReadingHistoryStore,
    private val preferences: ReadingHistoryPreferences,
    scope: CoroutineScope,
    private val clock: Clock = Clock.systemUTC(),
    private val isDemo: () -> Boolean = { false }
) {
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (write in writes) write()
        }
    }

    fun isEnabled(): Boolean = preferences.isReadingHistoryEnabled()

    fun observeEnabled(): Flow<Boolean> = preferences.observeReadingHistoryEnabled()

    fun setEnabled(enabled: Boolean) = preferences.setReadingHistoryEnabled(enabled)

    fun observeSummary(): Flow<ReadingHistorySummary> = store.observeSummary()

    fun newSessionTracker(): ReadingSessionTracker = ReadingSessionTracker(now = clock::instant)

    fun recordImpressions(entryIds: Collection<Long>) {
        if (entryIds.isEmpty()) return
        val seenAt = clock.instant()
        record { store.recordImpressions(entryIds.toSet(), seenAt) }
    }

    fun recordSession(session: ReadingSession?) {
        session ?: return
        record { store.recordSession(session) }
    }

    fun recordInteraction(entryId: Long, interaction: ArticleInteraction) {
        val occurredAt = clock.instant()
        record { store.recordInteraction(entryId, interaction, occurredAt) }
    }

    fun recordInteractions(entryIds: Set<Long>, interaction: ArticleInteraction) {
        if (entryIds.isEmpty()) return
        val now = clock.instant()
        record { store.recordInteractions(entryIds, interaction, now) }
    }

    fun recordBulkRead(markedAt: Instant, interaction: ArticleInteraction) {
        record { store.recordBulkRead(markedAt, interaction) }
    }

    fun forgetBulkRead(markedAt: Instant) {
        if (isDemo()) return
        enqueue { store.forgetBulkRead(markedAt) }
    }

    suspend fun awaitPendingWrites() = awaitInOrder { Unit }

    suspend fun exportJson(): String = awaitInOrder { store.exportJson(clock.instant()) }

    suspend fun importJson(json: String) = awaitInOrder {
        check(isEnabled()) { "Reading history is turned off" }
        store.importJson(json, readingHistoryRetentionCutoff(clock.instant()))
    }

    suspend fun clear() = awaitInOrder { store.clear() }

    private fun record(write: suspend () -> Unit) {
        if (isDemo() || !isEnabled()) return
        enqueue(write)
    }

    private fun enqueue(write: suspend () -> Unit) {
        writes.trySend { runCatchingCancellable { write() } }
    }

    private suspend fun <T> awaitInOrder(operation: suspend () -> T): T {
        val result = CompletableDeferred<Result<T>>()
        writes.send { result.complete(runCatchingCancellable { operation() }) }
        return result.await().getOrThrow()
    }
}
