package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hiosdra.hreader.core.application.usecase.story.StoryGroupingResult
import com.hiosdra.hreader.core.application.usecase.story.StoryGroupingUseCase
import kotlinx.coroutines.CancellationException

class StoryGroupingWorker(
    appContext: Context,
    params: WorkerParameters,
    private val storyGrouping: StoryGroupingUseCase
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        when (val result = storyGrouping.refresh()) {
            StoryGroupingResult.ModelUnavailable -> Log.i(TAG, "EmbeddingGemma is not bundled in this build")
            is StoryGroupingResult.Grouped -> Log.d(TAG, "Embedded ${result.embedded}, linked ${result.linkedArticles}")
            is StoryGroupingResult.Failed -> Log.w(TAG, "Story grouping stopped after ${result.embedded}", result.error)
        }
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Story grouping failed", e)
        Result.success()
    }

    private companion object {
        const val TAG = "StoryGroupingWorker"
    }
}
