package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.hiosdra.hreader.core.application.port.out.EmbeddingModelDownloadRequester
import com.hiosdra.hreader.core.application.port.out.EmbeddingModelGateway
import java.util.concurrent.TimeUnit

private const val BACKOFF_MINUTES = 1L
internal const val EMBEDDING_MODEL_WORK = "DownloadEmbeddingModel"

class EmbeddingModelDownloadScheduler(
    context: Context,
    private val model: EmbeddingModelGateway,
    private val workManagerProvider: (Context) -> WorkManager = { appContext ->
        WorkManager.getInstance(appContext)
    }
) : EmbeddingModelDownloadRequester {
    private val appContext = context.applicationContext

    override fun enqueueDownload() {
        if (!model.isSupported() || model.isInstalled()) return
        val download = OneTimeWorkRequestBuilder<EmbeddingModelDownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.UNMETERED)
                    .setRequiresBatteryNotLow(true)
                    .setRequiresStorageNotLow(true)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
            .build()
        val grouping = OneTimeWorkRequestBuilder<StoryGroupingWorker>()
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        workManagerProvider(appContext)
            .beginUniqueWork(EMBEDDING_MODEL_WORK, ExistingWorkPolicy.KEEP, download)
            .then(grouping)
            .enqueue()
    }
}
