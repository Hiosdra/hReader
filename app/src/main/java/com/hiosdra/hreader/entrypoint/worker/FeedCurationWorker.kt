package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hiosdra.hreader.core.application.ai.GemmaModelNotInstalledException
import com.hiosdra.hreader.core.application.usecase.curation.CurationRunResult
import com.hiosdra.hreader.core.application.usecase.curation.CurationUseCase
import com.hiosdra.hreader.core.application.usecase.curation.DailyDigestUseCase
import kotlinx.coroutines.CancellationException

class FeedCurationWorker(
    appContext: Context,
    params: WorkerParameters,
    private val curation: CurationUseCase,
    private val digests: DailyDigestUseCase
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        val outcomes = buildList {
            addAll(digests.refreshDueDigests())
            if (curation.suggestionsAreDue()) add(curation.suggestMuteRules())
        }
        outcomes.filterIsInstance<CurationRunResult.Failed>()
            .filterNot { it.error is GemmaModelNotInstalledException }
            .forEach { Log.w(TAG, "Feed curation step failed", it.error) }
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
