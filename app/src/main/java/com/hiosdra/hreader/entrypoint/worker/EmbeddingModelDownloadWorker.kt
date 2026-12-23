package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hiosdra.hreader.core.application.port.out.EmbeddingModelGateway
import com.hiosdra.hreader.core.application.port.out.ErrorReporter
import kotlinx.coroutines.CancellationException

private const val MAX_RUN_ATTEMPTS = 5

class EmbeddingModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
    private val model: EmbeddingModelGateway,
    private val errorReporter: ErrorReporter
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        model.download()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Embedding model download failed", e)
        if (e.isRetryable() && runAttemptCount < MAX_RUN_ATTEMPTS) {
            Result.retry()
        } else {
            errorReporter.captureException(e, "embedding_model_download")
            Result.failure()
        }
    }

    private companion object {
        const val TAG = "EmbeddingModelDownload"
    }
}
