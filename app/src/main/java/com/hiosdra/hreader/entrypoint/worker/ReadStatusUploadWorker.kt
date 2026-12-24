package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hiosdra.hreader.core.application.port.out.ArticleSyncStore
import com.hiosdra.hreader.core.application.sync.SyncFailureStage

private const val MAX_RUN_ATTEMPTS = 5

class ReadStatusUploadWorker(
    appContext: Context,
    params: WorkerParameters,
    private val articles: ArticleSyncStore
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val failure = articles.uploadReadStatuses()?.toSyncFailure(SyncFailureStage.STATUS_UPLOAD)
        val shouldRetry = failure?.retryable == true && runAttemptCount < MAX_RUN_ATTEMPTS
        return if (shouldRetry) Result.retry() else Result.success()
    }
}
