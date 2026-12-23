package com.hiosdra.hreader.entrypoint.worker

import android.app.Application
import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.ListenableWorker.Result.Failure
import androidx.work.ListenableWorker.Result.Retry
import androidx.work.ListenableWorker.Result.Success
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.hiosdra.hreader.core.application.port.out.EmbeddingModelDownloadRequester
import com.hiosdra.hreader.core.application.port.out.EmbeddingModelGateway
import com.hiosdra.hreader.core.application.port.out.ErrorReporter
import com.hiosdra.hreader.core.application.usecase.story.StoryGroupingResult
import com.hiosdra.hreader.core.application.usecase.story.StoryGroupingUseCase
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class EmbeddingModelDownloadTest {
    private val context = RuntimeEnvironment.getApplication()
    private val model = mockk<EmbeddingModelGateway>(relaxed = true)
    private val errors = mockk<ErrorReporter>(relaxed = true)

    @Before
    fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(context)

    @After
    fun tearDown() = WorkManagerTestInitHelper.closeWorkDatabase()

    @Test
    fun `a missing model waits for an unmetered network and groups stories afterwards`() {
        every { model.isSupported() } returns true
        every { model.isInstalled() } returns false

        repeat(2) { EmbeddingModelDownloadScheduler(context, model).enqueueDownload() }

        val works = scheduled()
        assertEquals(setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED), works.map { it.state }.toSet())
        assertEquals(2, works.size)
        val download = works.single { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(NetworkType.UNMETERED, download.constraints.requiredNetworkType)
        assertTrue(download.constraints.requiresStorageNotLow())
    }

    @Test
    fun `nothing is downloaded when the model is present or cannot run`() {
        every { model.isSupported() } returns true
        every { model.isInstalled() } returns true
        EmbeddingModelDownloadScheduler(context, model).enqueueDownload()
        every { model.isSupported() } returns false
        every { model.isInstalled() } returns false
        EmbeddingModelDownloadScheduler(context, model).enqueueDownload()

        assertTrue(scheduled().isEmpty())
    }

    @Test
    fun `connection problems are retried and other failures are reported`() = runBlocking {
        assertTrue(download() is Success)
        coEvery { model.download() } throws IOException("offline")
        assertTrue(download() is Retry)
        coEvery { model.download() } throws IllegalStateException("checksum")
        assertTrue(download() is Failure)
        verify(exactly = 1) { errors.captureException(any(), "embedding_model_download") }
    }

    @Test
    fun `story grouping asks for the model when it is missing`() = runBlocking {
        val grouping = mockk<StoryGroupingUseCase>()
        val requester = mockk<EmbeddingModelDownloadRequester>(relaxed = true)
        coEvery { grouping.refresh() } returns StoryGroupingResult.Grouped(0, 0)
        run<StoryGroupingWorker> { StoryGroupingWorker(context, it, grouping, requester) }
        verify(exactly = 0) { requester.enqueueDownload() }
        coEvery { grouping.refresh() } returns StoryGroupingResult.ModelUnavailable
        run<StoryGroupingWorker> { StoryGroupingWorker(context, it, grouping, requester) }
        verify(exactly = 1) { requester.enqueueDownload() }
    }

    private fun scheduled() =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(EMBEDDING_MODEL_WORK).get()

    private suspend fun download() =
        run<EmbeddingModelDownloadWorker> { EmbeddingModelDownloadWorker(context, it, model, errors) }

    private suspend inline fun <reified W : androidx.work.CoroutineWorker> run(
        crossinline create: (WorkerParameters) -> W
    ): ListenableWorker.Result = TestListenableWorkerBuilder<W>(context)
        .setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                create(workerParameters)
        }).build().doWork()
}
