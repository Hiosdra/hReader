package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hiosdra.hreader.core.application.ai.GemmaModelNotInstalledException
import com.hiosdra.hreader.core.application.usecase.curation.CurationRunResult
import com.hiosdra.hreader.core.application.usecase.curation.CurationUseCase
import com.hiosdra.hreader.core.application.usecase.triage.ArticleTriageUseCase
import com.hiosdra.hreader.core.application.usecase.triage.TriageRunResult
import kotlinx.coroutines.CancellationException

class FeedCurationWorker(
    appContext: Context,
    params: WorkerParameters,
    private val curation: CurationUseCase,
    private val triage: ArticleTriageUseCase
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        val triageResult = triage.classifyPending()
        if (triageResult is TriageRunResult.Failed && triageResult.error !is GemmaModelNotInstalledException) {
            Log.w(TAG, "Article triage failed", triageResult.error)
        }
        if (curation.suggestionsAreDue()) {
            val suggestion = curation.suggestMuteRules()
            if (suggestion is CurationRunResult.Failed && suggestion.error !is GemmaModelNotInstalledException) {
                Log.w(TAG, "Mute rule suggestion failed", suggestion.error)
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
