package com.hiosdra.hreader.entrypoint.worker

import android.app.Application
import android.content.Context
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.ListenableWorker.Result.Retry
import androidx.work.ListenableWorker.Result.Success
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.hiosdra.hreader.core.application.observability.SyncPerformanceOperation
import com.hiosdra.hreader.core.application.port.out.ErrorReporter
import com.hiosdra.hreader.core.application.port.out.OfflineImageStore
import com.hiosdra.hreader.core.application.port.out.SyncPerformanceTracker
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import com.hiosdra.hreader.core.application.sync.SyncMode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleImageWorkerTestApplication::class, sdk = [35])
class ArticleImageWorkerRobolectricTest {
    private val images = mockk<OfflineImageStore>(relaxed = true)
    private val errors = mockk<ErrorReporter>(relaxed = true)
    private val preferences = mockk<SyncPreferences>(relaxed = true).also {
        every { it.getSyncMode() } returns SyncMode.SAFE
    }

    @Test
    fun `background download leaves unavailable images alone`() = runBlocking {
        assertTrue(worker().doWork() is Success)

        coVerify(exactly = 1) { images.downloadMissingImages(SyncMode.SAFE, any()) }
        coVerify(exactly = 0) { images.retryUnavailableImages() }
    }

    @Test
    fun `a requested download tries unavailable images again but only once`() = runBlocking {
        val request = Data.Builder().putBoolean(KEY_RETRY_UNAVAILABLE_IMAGES, true).build()

        worker(request).doWork()
        worker(request, attempt = 1).doWork()

        coVerify(exactly = 1) { images.retryUnavailableImages() }
    }

    @Test
    fun `quiet hours hold back only the background download`() = runBlocking {
        every { preferences.getQuietHoursEnabled() } returns true
        every { preferences.getQuietHoursStartHour() } returns 22
        every { preferences.getQuietHoursEndHour() } returns 7

        assertTrue(worker().doWork() is Success)
        coVerify(exactly = 0) { images.downloadMissingImages(any(), any()) }

        worker(Data.Builder().putBoolean(KEY_IGNORE_QUIET_HOURS, true).build()).doWork()
        coVerify(exactly = 1) { images.downloadMissingImages(any(), any()) }
    }

    @Test
    fun `a failure is retried and never blocks the pages that follow`() = runBlocking {
        coEvery { images.downloadMissingImages(any(), any()) } throws IOException("disk")

        assertTrue(worker().doWork() is Retry)
        verify(exactly = 0) { errors.captureException(any(), any()) }

        assertTrue(worker(attempt = 3).doWork() is Success)
        verify(exactly = 1) { errors.captureException(any(), "article_images") }
    }

    private fun worker(input: Data = Data.EMPTY, attempt: Int = 0): ArticleImageWorker {
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker = ArticleImageWorker(
                appContext,
                workerParameters,
                images,
                DirectPerformanceTracker(),
                preferences,
                errors,
                Clock.fixed(Instant.parse("2026-08-30T23:00:00Z"), ZoneOffset.UTC)
            )
        }
        return TestListenableWorkerBuilder.from(
            RuntimeEnvironment.getApplication(),
            ArticleImageWorker::class.java
        ).setWorkerFactory(factory).setInputData(input).setRunAttemptCount(attempt).build()
    }

    private class DirectPerformanceTracker : SyncPerformanceTracker by mockk(relaxed = true) {
        override suspend fun <T> measureSyncTime(
            operation: SyncPerformanceOperation,
            block: suspend () -> T
        ): T = block()
    }
}

internal class ArticleImageWorkerTestApplication : Application()
