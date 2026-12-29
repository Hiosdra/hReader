package com.hiosdra.hreader.adapter.preferences

import com.hiosdra.hreader.core.application.port.out.SmartFeaturesPreferences
import kotlinx.coroutines.flow.Flow

internal class SmartFeaturesPreferencesStore(
    private val storage: PreferenceStorage
) : SmartFeaturesPreferences {
    override suspend fun readSmartFeaturesEnabled(): Boolean {
        storage.awaitReady()
        return areSmartFeaturesEnabled()
    }

    override fun areSmartFeaturesEnabled(): Boolean =
        storage.value(SmartFeaturesPreferenceKeys.smartFeaturesEnabled, true)

    override fun setSmartFeaturesEnabled(enabled: Boolean) {
        storage.set(SmartFeaturesPreferenceKeys.smartFeaturesEnabled, enabled)
    }

    override fun observeSmartFeaturesEnabled(): Flow<Boolean> =
        storage.observeValue(SmartFeaturesPreferenceKeys.smartFeaturesEnabled, true)
}
