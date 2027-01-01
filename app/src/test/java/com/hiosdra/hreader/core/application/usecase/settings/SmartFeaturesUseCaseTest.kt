package com.hiosdra.hreader.core.application.usecase.settings

import com.hiosdra.hreader.core.application.port.out.FakeSmartFeaturesPreferences
import com.hiosdra.hreader.core.application.port.out.GemmaModelDownloadRequester
import com.hiosdra.hreader.core.application.port.out.GemmaModelLifecycle
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.port.out.SyncRequester
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartFeaturesUseCaseTest {
    private val work = mockk<SyncRequester>(relaxed = true)
    private val stories = mockk<StoryStore>(relaxed = true)
    private val downloads = mockk<GemmaModelDownloadRequester>(relaxed = true)
    private val gemma = mockk<GemmaModelLifecycle>(relaxed = true)

    @Test
    fun demoLinksRespectOptOutAndReturnWhenReenabled() = kotlinx.coroutines.runBlocking {
        var refreshes = 0
        val useCase = SmartFeaturesUseCase(
            FakeSmartFeaturesPreferences(false), work, stories, downloads, gemma, CoroutineScope(Dispatchers.Unconfined)
        ) { refreshes++ }
        useCase.refreshDemoStories()
        assertTrue(refreshes == 0)
        useCase.setEnabled(true)
        assertTrue(refreshes == 1)
        useCase.setEnabled(false)
        useCase.refreshDemoStories()
        assertTrue(refreshes == 1)
    }

    private fun useCase(enabled: Boolean) = SmartFeaturesUseCase(
        FakeSmartFeaturesPreferences(enabled), work, stories, downloads, gemma, CoroutineScope(Dispatchers.Unconfined)
    )

    @Test
    fun `turning off stops the work before forgetting the story links`() {
        val useCase = useCase(enabled = true)

        useCase.setEnabled(false)

        assertFalse(useCase.areEnabled())
        coVerifyOrder {
            work.cancelSmartWork()
            downloads.cancelDownload()
            stories.clear()
            gemma.close()
        }
        verify(exactly = 0) { work.resumeSmartWork() }
    }

    @Test
    fun `turning on resumes the work`() {
        val useCase = useCase(enabled = false)

        useCase.setEnabled(true)

        assertTrue(useCase.areEnabled())
        verify(exactly = 1) { work.resumeSmartWork() }
        coVerify(exactly = 0) { stories.clear() }
    }

    @Test
    fun `startup retries cleanup for a persisted opt out`() {
        useCase(enabled = false).restoreDisabledState()

        coVerifyOrder {
            work.cancelSmartWork()
            downloads.cancelDownload()
            stories.clear()
            gemma.close()
        }
    }

    @Test
    fun `startup leaves enabled features alone`() {
        useCase(enabled = true).restoreDisabledState()

        verify(exactly = 0) { work.resumeSmartWork() }
        coVerify(exactly = 0) { work.cancelSmartWork() }
    }

    @Test
    fun `an unchanged choice does nothing`() {
        useCase(enabled = true).setEnabled(true)

        verify(exactly = 0) { work.resumeSmartWork() }
        coVerify(exactly = 0) { work.cancelSmartWork() }
    }
}
