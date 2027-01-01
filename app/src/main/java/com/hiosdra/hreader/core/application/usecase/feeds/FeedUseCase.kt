package com.hiosdra.hreader.core.application.usecase.feeds

import com.hiosdra.hreader.core.application.port.out.SmartFeaturesPreferences
import com.hiosdra.hreader.core.application.port.out.FeedStore
import com.hiosdra.hreader.core.application.port.out.NetworkStatus
import kotlinx.coroutines.flow.StateFlow

class FeedUseCase(
    feeds: FeedStore,
    network: NetworkStatus,
    private val smartFeatures: SmartFeaturesPreferences,
    private val demoActive: () -> Boolean = { false }
) : FeedStore by feeds {
    val isDemo: Boolean get() = demoActive()
    val isOnline: StateFlow<Boolean> = network.isOnline

    fun smartFeaturesEnabled(): Boolean = smartFeatures.areSmartFeaturesEnabled()
}
