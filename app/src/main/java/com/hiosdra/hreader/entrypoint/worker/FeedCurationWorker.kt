package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hiosdra.hreader.core.application.ai.GemmaModelNotInstalledException
import com.hiosdra.hreader.core.application.usecase.curation.CurationRunResult
import com.hiosdra.hreader.core.application.usecase.curation.CurationUseCase
import kotlinx.coroutines.CancellationException

class FeedCurationWorker(
    appContext: Context,
    params: WorkerParameters,
    private val curation: CurationUseCase
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        if (curation.suggestionsAreDue()) {
            val result = curation.suggestMuteRules()
            if (result is CurationRunResult.Failed && result.error !is GemmaModelNotInstalledException) {
                Log.w(TAG, "Mute rule suggestion failed", result.error)
            }
        }
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Feed curation failed", e)
        Result.success()
    }

    private companion object {
        const val TAG = "FeedCurationWorker"
    }
}
