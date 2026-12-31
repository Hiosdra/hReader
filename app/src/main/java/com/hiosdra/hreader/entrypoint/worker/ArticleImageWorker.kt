package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.observability.SyncPerformanceOperation
import com.hiosdra.hreader.core.application.port.out.ErrorReporter
import com.hiosdra.hreader.core.application.port.out.OfflineImageStore
import com.hiosdra.hreader.core.application.port.out.SyncPerformanceTracker
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import com.hiosdra.hreader.entrypoint.notification.AppNotificationFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Clock
import java.util.concurrent.atomic.AtomicInteger

private const val MAX_RUN_ATTEMPTS = 3
private const val PROGRESS_REPORT_INTERVAL_MILLIS = 1000L
private const val TAG = "ArticleImageWorker"

class ArticleImageWorker(
    appContext: Context,
    params: WorkerParameters,
    private val images: OfflineImageStore,
    private val performance: SyncPerformanceTracker,
    private val preferences: SyncPreferences,
    private val errorReporter: ErrorReporter,
    private val clock: Clock
) : CoroutineWorker(appContext, params) {
    private val done = AtomicInteger()
    private val total = AtomicInteger()
    private var foregroundUnavailable = false

    override suspend fun getForegroundInfo(): ForegroundInfo =
        AppNotificationFactory.syncForegroundInfo(
            context = applicationContext,
            workerId = id,
            title = inputData.getString(KEY_OPERATION_TITLE)
                ?: applicationContext.getString(R.string.notification_offline_title),
            text = applicationContext.getString(R.string.notification_images_text),
            done = done.get(),
            total = total.get()
        )

    override suspend fun doWork(): Result {
        if (isSilencedByQuietHours(preferences, clock)) return Result.success()
        return try {
            if (inputData.getBoolean(KEY_RETRY_UNAVAILABLE_IMAGES, false) && runAttemptCount == 0) {
                images.retryUnavailableImages()
            }
            download()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Article images could not be downloaded", e)
            if (runAttemptCount < MAX_RUN_ATTEMPTS) {
                Result.retry()
            } else {
                errorReporter.captureException(e, "article_images")
                Result.success()
            }
        }
    }

    private suspend fun download() = coroutineScope {
        val reporter = launch {
            while (isActive) {
                publishProgress()
                delay(PROGRESS_REPORT_INTERVAL_MILLIS)
            }
        }
        try {
            performance.measureSyncTime(SyncPerformanceOperation.ARTICLE_IMAGES_DOWNLOAD) {
                images.downloadMissingImages(preferences.getSyncMode()) { completed, expected ->
                    done.set(completed)
                    total.set(expected)
                }
            }
        } finally {
            reporter.cancel()
        }
    }

    private suspend fun publishProgress() {
        setProgress(workDataOf(KEY_PROGRESS_DONE to done.get(), KEY_PROGRESS_TOTAL to total.get()))
        if (!inputData.getBoolean(KEY_USER_VISIBLE, false) || foregroundUnavailable) return
        if (!setForegroundIfAllowed({ getForegroundInfo() }, { setForeground(it) })) {
            foregroundUnavailable = true
            Log.w(TAG, "Foreground notification unavailable; continuing without it")
        }
    }
}
