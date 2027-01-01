package com.hiosdra.hreader.core.application.usecase.settings

import com.hiosdra.hreader.core.application.port.out.GemmaModelDownloadRequester
import com.hiosdra.hreader.core.application.port.out.GemmaModelLifecycle
import com.hiosdra.hreader.core.application.port.out.SmartFeaturesPreferences
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.port.out.SyncRequester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SmartFeaturesUseCase(
    private val preferences: SmartFeaturesPreferences,
    private val work: SyncRequester,
    private val stories: StoryStore,
    private val gemmaDownloads: GemmaModelDownloadRequester,
    private val gemma: GemmaModelLifecycle,
    private val scope: CoroutineScope,
    private val refreshDemoLinks: suspend () -> Unit = {}
) {
    private val transitions = Mutex()

    fun areEnabled(): Boolean = preferences.areSmartFeaturesEnabled()

    fun setEnabled(enabled: Boolean) {
        if (enabled == areEnabled()) return
        preferences.setSmartFeaturesEnabled(enabled)
        applyPreference()
    }

    fun restoreDisabledState() {
        if (!areEnabled()) applyPreference()
    }

    internal suspend fun refreshDemoStories() = transitions.withLock {
        if (areEnabled()) refreshDemoLinks()
    }

    private fun applyPreference() {
        scope.launch {
            transitions.withLock {
                if (areEnabled()) {
                    work.resumeSmartWork()
                    refreshDemoLinks()
                } else {
                    stopEverything()
                }
            }
        }
    }

    private suspend fun stopEverything() {
        work.cancelSmartWork()
        gemmaDownloads.cancelDownload()
        stories.clear()
        gemma.close()
    }
}
