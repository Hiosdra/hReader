package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hiosdra.hreader.core.application.port.out.FeedIconStore
import kotlinx.coroutines.CancellationException

class FeedIconWorker(
    appContext: Context,
    params: WorkerParameters,
    private val icons: FeedIconStore
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        try {
            icons.refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Feed icons could not be refreshed", e)
        }
        return Result.success()
    }

    private companion object {
        const val TAG = "FeedIconWorker"
    }
}
