package com.hiosdra.hreader.adapter.persistence

import android.util.Log
import com.hiosdra.hreader.core.application.exception.StaleSyncSessionException
import com.hiosdra.hreader.core.application.port.out.BackendIdentity
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.core.application.port.out.PendingArticleStatus
import com.hiosdra.hreader.core.application.port.out.PendingChangeStore
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val STATUS_UPDATE_CHUNK = 200
private const val MAX_CONCURRENT_STATUS_PUSHES = 4

internal class PendingArticleStatusUploader(
    private val api: FeedBackend,
    private val backendIdentity: BackendIdentity,
    private val pendingChanges: PendingChangeStore
) {
    suspend fun snapshot(): Set<PendingArticleStatus> = pendingChanges.getPendingStatuses().toSet()

    suspend fun push(ownerKey: String, snapshot: Set<PendingArticleStatus>): Exception? {
        if (snapshot.isEmpty()) return null
        val pending = pendingChanges.getPendingStatuses().filter(snapshot::contains)
        if (pending.isEmpty()) return null
        var failure: Exception? = null
        Log.i(TAG, "Pushing ${pending.size} queued status changes")
        val limiter = Semaphore(MAX_CONCURRENT_STATUS_PUSHES)
        pending.groupBy { it.status ?: ArticleStatus.UNREAD }.forEach { (status, queued) ->
            checkSession(ownerKey)
            val chunks = queued.map { it.id }.chunked(STATUS_UPDATE_CHUNK)
            val outcomes = if (chunks.size == 1) {
                listOf(pushChunk(ownerKey, chunks.single(), status))
            } else {
                coroutineScope {
                    chunks.map { chunk ->
                        async { limiter.withPermit { pushChunk(ownerKey, chunk, status) } }
                    }.awaitAll()
                }
            }
            val succeededIds = mutableListOf<String>()
            for (outcome in outcomes) {
                when (outcome) {
                    is ChunkPushOutcome.Succeeded -> succeededIds.addAll(outcome.ids)
                    is ChunkPushOutcome.Failed -> {
                        if (failure == null) failure = outcome.error
                    }
                }
            }
            if (succeededIds.isNotEmpty()) {
                checkSession(ownerKey)
                pendingChanges.clearPendingStatuses(succeededIds, status)
            }
        }
        return failure
    }

    private suspend fun pushChunk(
        ownerKey: String,
        chunk: List<String>,
        status: ArticleStatus
    ): ChunkPushOutcome = try {
        checkSession(ownerKey)
        api.updateEntriesStatus(chunk.map { it.toLong() }, status)
        checkSession(ownerKey)
        ChunkPushOutcome.Succeeded(chunk)
    } catch (error: CancellationException) {
        throw error
    } catch (error: StaleSyncSessionException) {
        throw error
    } catch (error: Exception) {
        Log.w(TAG, "Status push failed; queued for the next sync: ${error.message}")
        ChunkPushOutcome.Failed(error)
    }

    private fun checkSession(ownerKey: String) {
        if (ownerKey.isNotBlank() && backendIdentity.cacheOwnerKey() != ownerKey) {
            throw StaleSyncSessionException()
        }
    }

    private sealed interface ChunkPushOutcome {
        data class Succeeded(val ids: List<String>) : ChunkPushOutcome
        data class Failed(val error: Exception) : ChunkPushOutcome
    }

    private companion object {
        const val TAG = "PendingStatusUploader"
    }
}
