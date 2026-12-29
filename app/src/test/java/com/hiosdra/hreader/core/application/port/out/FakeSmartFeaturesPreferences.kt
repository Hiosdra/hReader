package com.hiosdra.hreader.core.application.port.out

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeSmartFeaturesPreferences(enabled: Boolean = true) : SmartFeaturesPreferences {
    private val state = MutableStateFlow(enabled)

    override suspend fun readSmartFeaturesEnabled(): Boolean = state.value

    override fun areSmartFeaturesEnabled(): Boolean = state.value

    override fun setSmartFeaturesEnabled(enabled: Boolean) {
        state.value = enabled
    }

    override fun observeSmartFeaturesEnabled(): Flow<Boolean> = state
}
