package com.hiosdra.hreader.entrypoint.worker

import com.hiosdra.hreader.core.application.port.out.FakeSmartFeaturesPreferences
import com.hiosdra.hreader.core.application.sync.OfflinePreparationStage
import com.hiosdra.hreader.core.application.sync.SyncOperationId
import com.hiosdra.hreader.core.application.sync.SyncOperationState
import android.app.Application
import android.content.Context
import android.net.NetworkCapabilities
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.Operation
import androidx.work.PeriodicWorkRequest
import androidx.work.impl.utils.futures.SettableFuture
import androidx.work.WorkContinuation
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.hiosdra.hreader.adapter.system.NetworkMonitor
import com.hiosdra.hreader.core.application.ai.AiModel
import com.hiosdra.hreader.core.application.port.out.AiPreferences
import com.hiosdra.hreader.core.application.port.out.BackendPreferences
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow

@RunWith(RobolectricTestRunner::class)
@Config(application = SyncSchedulerTestApplication::class, sdk = [35])
class SyncSchedulerTest {
    private fun <T> completedFuture(value: T) = SettableFuture.create<T>().also { it.set(value) }

    private val context = mockk<Context>(relaxed = true)
    private val backendPreferences = mockk<BackendPreferences>(relaxed = true)
    private val syncPreferences = mockk<SyncPreferences>(relaxed = true)
    private val aiPreferences = mockk<AiPreferences>(relaxed = true)
    private val smartFeatures = FakeSmartFeaturesPreferences()
    private val networkMonitor = mockk<NetworkMonitor>(relaxed = true)
    private val workManager = mockk<WorkManager>(relaxed = true)
    private val workContinuation = mockk<WorkContinuation>(relaxed = true)
    private val cancelOperation = mockk<Operation>()
    private val scheduler = SyncScheduler(
        context = context,
        backendPreferences = backendPreferences,
        syncPreferences = syncPreferences,
        networkMonitor = networkMonitor,
        aiPreferences = aiPreferences,
        smartFeatures = smartFeatures,
        workManagerProvider = { workManager }
    )

    init {
        every { backendPreferences.hasBackendCredentials() } returns true
        every { syncPreferences.getSyncWhileRoaming() } returns true
        every { context.getString(any()) } returns "Sync"
        every { cancelOperation.result } returns completedFuture(Operation.SUCCESS)
        every { workManager.cancelUniqueWork(any()) } returns cancelOperation
        every { workManager.getWorkInfosForUniqueWorkFlow(any()) } returns flowOf(emptyList())
        every {
            workManager.beginUniqueWork(
                any<String>(),
                any<ExistingWorkPolicy>(),
                any<OneTimeWorkRequest>()
            )
        } returns workContinuation
        every { workContinuation.then(any<OneTimeWorkRequest>()) } returns workContinuation
    }

    @Test
    fun demoRunsOfflineWithoutNetworkPrefetch() {
        every { backendPreferences.getBackendType() } returns com.hiosdra.hreader.core.domain.model.BackendType.DEMO
        val request = slot<OneTimeWorkRequest>()
        scheduler.syncNow(forceFullSync = true, userVisible = true)
        verify { workManager.enqueueUniqueWork("SyncPipeline", ExistingWorkPolicy.REPLACE, capture(request)) }
        assertEquals(NetworkType.NOT_REQUIRED, request.captured.workSpec.constraints.requiredNetworkType)
        verify(exactly = 0) { workContinuation.then(any<OneTimeWorkRequest>()) }
    }

    @Test
    fun prepareForOffline_replacesTheExistingSyncPipeline() {
        val request = slot<OneTimeWorkRequest>()

        every {
            workManager.beginUniqueWork(
                "SyncPipeline",
                ExistingWorkPolicy.REPLACE,
                capture(request)
            )
        } returns workContinuation

        assertNotNull(scheduler.prepareForOffline())

        assertTrue(request.captured.tags.contains("OfflinePreparation"))
        verify {
            workManager.beginUniqueWork(
                "SyncPipeline",
                ExistingWorkPolicy.REPLACE,
                any<OneTimeWorkRequest>()
            )
        }
        verify(exactly = 2) { workContinuation.then(any<OneTimeWorkRequest>()) }
        assertTrue(request.captured.tags.none { it == "FullOfflinePreparation" })
    }

    @Test
    fun cancelAllSync_cancelsTheActiveWorkOnly() = runBlocking {
        every {
            workManager.getWorkInfosForUniqueWorkFlow("ContentSyncWorker")
        } returns flowOf(listOf(workInfo(WorkInfo.State.RUNNING)), emptyList())
        every {
            workManager.getWorkInfosForUniqueWorkFlow("SyncPipeline")
        } returns flowOf(listOf(workInfo(WorkInfo.State.ENQUEUED)), emptyList())
        every {
            workManager.getWorkInfosForUniqueWorkFlow("SyncMaintenance")
        } returns flowOf(listOf(workInfo(WorkInfo.State.BLOCKED)), emptyList())

        scheduler.cancelAllSync()

        verify { workManager.cancelUniqueWork("ContentSyncWorker") }
        verify { workManager.cancelUniqueWork("SyncPipeline") }
        verify { workManager.cancelUniqueWork("SyncMaintenance") }
        verify { workManager.cancelUniqueWork("AiPreload") }
        verify { workManager.cancelUniqueWork("ReadStatusUpload") }
        verify { workManager.cancelUniqueWork("ArticleImages") }
        verify(exactly = 6) { workManager.cancelUniqueWork(any()) }
    }

    @Test
    fun smartFeaturesOff_enqueuesOnlySyncAndMaintenance() {
        smartFeatures.setSmartFeaturesEnabled(false)

        scheduler.schedulePeriodicSync()
        scheduler.syncNow()
        scheduler.enqueueAfterDownload()
        scheduler.resumeSmartWork()

        verify(exactly = 0) {
            workManager.enqueueUniqueWork("AiPreload", any<ExistingWorkPolicy>(), any<OneTimeWorkRequest>())
        }
        verify(exactly = 0) {
            workManager.enqueueUniqueWork("StoryGrouping", any<ExistingWorkPolicy>(), any<OneTimeWorkRequest>())
        }
        verify(exactly = 0) {
            workManager.enqueueUniquePeriodicWork("FeedCuration", any(), any())
        }
        verify { workManager.enqueueUniqueWork("SyncMaintenance", any<ExistingWorkPolicy>(), any<OneTimeWorkRequest>()) }
    }

    @Test
    fun resumeSmartWork_schedulesCurationAndStoryGrouping() {
        scheduler.resumeSmartWork()

        verify { workManager.enqueueUniquePeriodicWork("FeedCuration", any(), any()) }
        verify {
            workManager.enqueueUniqueWork("StoryGrouping", any<ExistingWorkPolicy>(), any<OneTimeWorkRequest>())
        }
    }

    @Test
    fun cancelSmartWork_leavesSynchronizationAlone() = runBlocking {
        scheduler.cancelSmartWork()

        listOf("AiPreload", "FeedCuration", "StoryGrouping", "DownloadEmbeddingModel").forEach { name ->
            verify { workManager.cancelUniqueWork(name) }
        }
        verify(exactly = 4) { workManager.cancelUniqueWork(any()) }
    }

    @Test
    fun reconnecting_keepsOfflinePreparationRunning() {
        val online = MutableStateFlow(true)
        every { networkMonitor.isOnline } returns online
        val connected = SyncScheduler(
            context = context,
            backendPreferences = backendPreferences,
            syncPreferences = syncPreferences,
            networkMonitor = networkMonitor,
            aiPreferences = aiPreferences,
            smartFeatures = smartFeatures,
            scope = CoroutineScope(Dispatchers.Unconfined),
            workManagerProvider = { workManager }
        )
        connected.start()

        online.value = false
        online.value = true

        verify(exactly = 1) {
            workManager.beginUniqueWork("SyncPipeline", ExistingWorkPolicy.KEEP, any<OneTimeWorkRequest>())
        }
        verify(exactly = 0) {
            workManager.beginUniqueWork("SyncPipeline", ExistingWorkPolicy.REPLACE, any<OneTimeWorkRequest>())
        }
        verify(exactly = 1) {
            workManager.enqueueUniqueWork("ReadStatusUpload", ExistingWorkPolicy.REPLACE, any<OneTimeWorkRequest>())
        }
    }

    @Test
    fun backgroundSync_keepsAnExistingUserPipeline() {
        scheduler.enqueueBackgroundSyncChain()

        verify {
            workManager.beginUniqueWork(
                "SyncPipeline",
                ExistingWorkPolicy.KEEP,
                any<OneTimeWorkRequest>()
            )
        }
    }

    @Test
    fun resync_expeditesSyncAndContentStages() {
        val syncRequest = slot<OneTimeWorkRequest>()
        val stageRequests = mutableListOf<OneTimeWorkRequest>()

        every {
            workManager.beginUniqueWork(
                "SyncPipeline",
                ExistingWorkPolicy.REPLACE,
                capture(syncRequest)
            )
        } returns workContinuation
        every { workContinuation.then(capture(stageRequests)) } returns workContinuation

        assertNotNull(scheduler.resyncNow())

        assertTrue(syncRequest.captured.workSpec.expedited)
        assertTrue(stageRequests.first().workSpec.expedited)
        assertEquals(1, stageRequests.size)
    }

    @Test
    fun regularSync_doesNotBecomeExpedited() {
        val syncRequest = slot<OneTimeWorkRequest>()
        val stageRequests = mutableListOf<OneTimeWorkRequest>()

        every {
            workManager.beginUniqueWork(
                "SyncPipeline",
                ExistingWorkPolicy.REPLACE,
                capture(syncRequest)
            )
        } returns workContinuation
        every { workContinuation.then(capture(stageRequests)) } returns workContinuation

        assertNotNull(scheduler.syncNow())

        assertFalse(syncRequest.captured.workSpec.expedited)
        assertFalse(stageRequests.first().workSpec.expedited)
    }

    @Test
    fun syncPipeline_propagatesOneRunIdToAllHealthStages() {
        val syncRequest = slot<OneTimeWorkRequest>()
        val stageRequests = mutableListOf<OneTimeWorkRequest>()

        every {
            workManager.beginUniqueWork(
                "SyncPipeline",
                ExistingWorkPolicy.REPLACE,
                capture(syncRequest)
            )
        } returns workContinuation
        every { workContinuation.then(capture(stageRequests)) } returns workContinuation

        scheduler.syncNow()

        val runId = syncRequest.captured.workSpec.input.getString(KEY_SYNC_RUN_ID)
        assertNotNull(runId)
        assertEquals(runId, stageRequests.first().workSpec.input.getString(KEY_SYNC_RUN_ID))
    }

    @Test
    fun gemmaOverviewPreloadDoesNotRequireNetwork() {
        every { aiPreferences.getAiModelId() } returns AiModel.GEMMA_4_E2B_ID
        val request = capturePreload()

        scheduler.enqueueAfterDownload()

        assertEquals(NetworkType.NOT_REQUIRED, request.captured.workSpec.constraints.requiredNetworkType)
        assertTrue(request.captured.workSpec.constraints.requiresStorageNotLow())
        assertFalse(request.captured.workSpec.constraints.requiresBatteryNotLow())
        assertEquals(
            AiModel.GEMMA_4_E2B_ID,
            request.captured.workSpec.input.getString(KEY_AI_MODEL_ID)
        )
    }

    @Test
    fun cloudOverviewPreloadRequiresNetwork() {
        every { aiPreferences.getAiModelId() } returns AiModel.DEFAULT_ID
        val request = capturePreload()

        scheduler.enqueueAfterDownload()

        assertEquals(NetworkType.CONNECTED, request.captured.workSpec.constraints.requiredNetworkType)
        assertFalse(request.captured.workSpec.constraints.requiresBatteryNotLow())
        assertEquals(AiModel.DEFAULT_ID, request.captured.workSpec.input.getString(KEY_AI_MODEL_ID))
    }

    @Test
    fun periodicSync_usesCurrentIntervalAndNetworkConstraints() {
        val periodicRequest = slot<PeriodicWorkRequest>()
        every { syncPreferences.getSyncIntervalMinutes() } returns 30
        every { syncPreferences.getSyncOnUnmeteredOnly() } returns true
        every { syncPreferences.getSyncWhileRoaming() } returns true
        every {
            workManager.enqueueUniquePeriodicWork(
                "ContentSyncWorker",
                ExistingPeriodicWorkPolicy.UPDATE,
                capture(periodicRequest)
            )
        } returns cancelOperation

        scheduler.schedulePeriodicSync()

        assertEquals(30 * 60 * 1_000L, periodicRequest.captured.workSpec.intervalDuration)
        assertEquals(
            NetworkType.UNMETERED,
            periodicRequest.captured.workSpec.constraints.requiredNetworkType
        )
        assertTrue(periodicRequest.captured.workSpec.input.getBoolean(KEY_ENQUEUE_PREFETCH, false))
    }

    @Test
    fun sync_withoutRoaming_requiresACompatibleNetworkRequest() {
        val syncRequest = slot<OneTimeWorkRequest>()
        every { syncPreferences.getSyncOnUnmeteredOnly() } returns true
        every { syncPreferences.getSyncWhileRoaming() } returns false
        every {
            workManager.beginUniqueWork(
                "SyncPipeline",
                ExistingWorkPolicy.REPLACE,
                capture(syncRequest)
            )
        } returns workContinuation

        scheduler.syncNow()

        val constraints = syncRequest.captured.workSpec.constraints
        val networkRequest = checkNotNull(constraints.requiredNetworkRequest)
        assertTrue(networkRequest.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING))
        assertTrue(networkRequest.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
    }

    @Test
    fun periodicSync_isCancelledWhenCredentialsAreMissing() {
        every { backendPreferences.hasBackendCredentials() } returns false

        scheduler.schedulePeriodicSync()

        verify { workManager.cancelUniqueWork("ContentSyncWorker") }
        verify(exactly = 0) {
            workManager.enqueueUniquePeriodicWork(
                any(),
                any<ExistingPeriodicWorkPolicy>(),
                any<PeriodicWorkRequest>()
            )
        }
    }

    @Test
    fun fullOfflinePreparation_addsFullPageStageToThePipeline() {
        val request = slot<OneTimeWorkRequest>()

        every {
            workManager.beginUniqueWork(
                "SyncPipeline",
                ExistingWorkPolicy.REPLACE,
                capture(request)
            )
        } returns workContinuation

        assertNotNull(scheduler.prepareFullOffline())

        assertTrue(request.captured.tags.contains("FullOfflinePreparation"))
        verify(exactly = 3) { workContinuation.then(any<OneTimeWorkRequest>()) }
    }

    @Test
    fun travelMode_usesStorageAndBatteryConstraintsForEveryDownloadStage() {
        val syncRequest = slot<OneTimeWorkRequest>()
        val stageRequests = mutableListOf<OneTimeWorkRequest>()
        every {
            workManager.beginUniqueWork(
                "SyncPipeline",
                ExistingWorkPolicy.REPLACE,
                capture(syncRequest)
            )
        } returns workContinuation
        every { workContinuation.then(capture(stageRequests)) } returns workContinuation

        assertNotNull(scheduler.prepareTravelMode(fullOffline = true))

        assertFalse(syncRequest.captured.workSpec.expedited)
        assertTrue(syncRequest.captured.workSpec.constraints.requiresStorageNotLow())
        assertTrue(syncRequest.captured.workSpec.constraints.requiresBatteryNotLow())
        assertTrue(stageRequests[0].workSpec.constraints.requiresStorageNotLow())
        assertTrue(stageRequests[0].workSpec.constraints.requiresBatteryNotLow())
        assertTrue(stageRequests[1].workSpec.constraints.requiresStorageNotLow())
        assertTrue(stageRequests[1].workSpec.constraints.requiresBatteryNotLow())
        assertTrue(stageRequests[2].workSpec.constraints.requiresStorageNotLow())
        assertTrue(stageRequests[2].workSpec.constraints.requiresBatteryNotLow())
        assertEquals(3, stageRequests.size)
    }

    @Test
    fun identifies_each_offline_preparation_stage() {
        assertEquals(
            OfflinePreparationStage.SYNCING,
            offlinePreparationStage(setOf("OfflineSyncStage"))
        )
        assertEquals(
            OfflinePreparationStage.DOWNLOADING_CONTENT,
            offlinePreparationStage(setOf("OfflineContentStage"))
        )
        assertEquals(
            OfflinePreparationStage.DOWNLOADING_IMAGES,
            offlinePreparationStage(setOf("OfflineImagesStage"))
        )
        assertEquals(
            OfflinePreparationStage.ARCHIVING_PAGES,
            offlinePreparationStage(setOf("OfflinePagesStage"))
        )
        assertEquals(OfflinePreparationStage.IDLE, offlinePreparationStage(emptySet()))
    }

    @Test
    fun operationStatus_prefersFailureOverCompletedWork() {
        val status = operationStatus(
            listOf(
                workInfo(WorkInfo.State.SUCCEEDED),
                workInfo(WorkInfo.State.FAILED, "network")
            )
        )

        assertEquals(SyncOperationState.FAILED, status.state)
        assertEquals("network", status.errorMessage)
    }

    @Test
    fun operationStatus_reportsRunningWhenAnyStageIsActive() {
        val status = operationStatus(
            listOf(
                workInfo(WorkInfo.State.SUCCEEDED),
                workInfo(WorkInfo.State.ENQUEUED)
            )
        )

        assertEquals(SyncOperationState.RUNNING, status.state)
    }

    @Test
    fun operationStatus_reportsCancellationWhenNoStageIsActive() {
        val status = operationStatus(listOf(workInfo(WorkInfo.State.CANCELLED)))

        assertEquals(SyncOperationState.CANCELLED, status.state)
    }

    @Test
    fun observeOperation_reportsThePrimaryWorkStateWithoutWaitingForThePipeline() = runBlocking {
        val operationId = UUID.randomUUID()
        val info = workInfo(WorkInfo.State.SUCCEEDED).also {
            every { it.id } returns operationId
        }
        every { workManager.getWorkInfoByIdFlow(operationId) } returns flowOf(info)

        val id = SyncOperationId(operationId.toString())
        val status = scheduler.observeOperation(id).first()

        assertEquals(SyncOperationState.SUCCEEDED, status.state)
        assertEquals(setOf(id), status.operationIds)
    }

    @Test
    fun nextScheduledSync_remainsVisibleWhilePeriodicWorkRuns() = runBlocking {
        val periodicity = mockk<WorkInfo.PeriodicityInfo>(relaxed = true)
        val info = workInfo(WorkInfo.State.RUNNING).also {
            every { it.periodicityInfo } returns periodicity
            every { it.nextScheduleTimeMillis } returns 42_000L
        }
        every { workManager.getWorkInfosForUniqueWorkFlow("ContentSyncWorker") } returns flowOf(listOf(info))

        assertEquals(42_000L, scheduler.observeNextScheduledSync().first())
    }

    @Test
    fun syncPipeline_neverWaitsForAiOrMaintenance() {
        val stageRequests = mutableListOf<OneTimeWorkRequest>()
        every { workContinuation.then(capture(stageRequests)) } returns workContinuation

        scheduler.prepareFullOffline()
        scheduler.syncNow()
        scheduler.enqueueBackgroundSyncChain()

        assertEquals(
            setOf(
                ArticleContentSyncWorker::class.java.name,
                ArticleImageWorker::class.java.name,
                FullPageSyncWorker::class.java.name
            ),
            stageRequests.map { it.workSpec.workerClassName }.toSet()
        )
    }

    @Test
    fun followUpWork_neverRestartsWhatIsAlreadyWaiting() {
        scheduler.enqueueAfterDownload()

        verify {
            workManager.enqueueUniqueWork("AiPreload", ExistingWorkPolicy.KEEP, any<OneTimeWorkRequest>())
            workManager.enqueueUniqueWork("SyncMaintenance", ExistingWorkPolicy.KEEP, any<OneTimeWorkRequest>())
        }
    }

    @Test
    fun articleImages_followTheirOwnNetworkSettingAndTheSyncOne() {
        val requests = mutableListOf<OneTimeWorkRequest>()
        every { syncPreferences.getImageDownloadEnabled() } returns true
        every {
            workManager.enqueueUniqueWork("ArticleImages", any<ExistingWorkPolicy>(), capture(requests))
        } returns cancelOperation

        for ((syncOnWifi, imagesOnWifi) in listOf(false to true, false to false, true to false)) {
            every { syncPreferences.getSyncOnUnmeteredOnly() } returns syncOnWifi
            every { syncPreferences.getImagesOnUnmeteredOnly() } returns imagesOnWifi
            scheduler.rescheduleImageDownload()
        }

        assertEquals(
            listOf(NetworkType.UNMETERED, NetworkType.CONNECTED, NetworkType.UNMETERED),
            requests.map { it.workSpec.constraints.requiredNetworkType }
        )
        verify(exactly = 3) {
            workManager.enqueueUniqueWork("ArticleImages", ExistingWorkPolicy.REPLACE, any<OneTimeWorkRequest>())
        }
    }

    @Test
    fun articleImages_continueAfterTheTextAndStopWhenTurnedOff() {
        every { syncPreferences.getImageDownloadEnabled() } returns true
        scheduler.enqueueAfterDownload(downloadImages = false)
        verify(exactly = 0) {
            workManager.enqueueUniqueWork("ArticleImages", any<ExistingWorkPolicy>(), any<OneTimeWorkRequest>())
        }
        scheduler.enqueueAfterDownload()
        verify(exactly = 1) {
            workManager.enqueueUniqueWork("ArticleImages", ExistingWorkPolicy.KEEP, any<OneTimeWorkRequest>())
        }

        every { syncPreferences.getImageDownloadEnabled() } returns false
        scheduler.rescheduleImageDownload()
        verify(exactly = 1) { workManager.cancelUniqueWork("ArticleImages") }
    }

    private fun capturePreload() = slot<OneTimeWorkRequest>().also { request ->
        every {
            workManager.enqueueUniqueWork("AiPreload", ExistingWorkPolicy.KEEP, capture(request))
        } returns cancelOperation
    }

    private fun workInfo(workState: WorkInfo.State, errorMessage: String? = null): WorkInfo =
        mockk<WorkInfo> {
            every { id } returns UUID.randomUUID()
            every { state } returns workState
            every { outputData } returns Data.Builder()
                .putString(KEY_ERROR_MESSAGE, errorMessage)
                .build()
        }
}

internal class SyncSchedulerTestApplication : Application()
