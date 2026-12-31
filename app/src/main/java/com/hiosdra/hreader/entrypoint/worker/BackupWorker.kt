package com.hiosdra.hreader.entrypoint.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hiosdra.hreader.core.application.usecase.settings.Backups
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import kotlin.random.Random

internal class BackupWorker(context: Context, params: WorkerParameters, private val backups: Backups) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        backups.save()
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        if (runAttemptCount < 4) Result.retry() else Result.failure()
    }

    companion object {
        fun schedule(context: Context, drive: Boolean?) {
            val manager = WorkManager.getInstance(context)
            val name = "settings-backups"
            if (drive == null) {
                manager.cancelUniqueWork(name)
                return
            }
            val request = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(Random.nextLong(20 * 60, 24 * 60), TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().apply {
                    if (drive) setRequiredNetworkType(NetworkType.CONNECTED)
                }.build()).build()
            manager.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
        }
    }
}
