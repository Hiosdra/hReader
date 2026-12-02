package com.hiosdra.hreader.adapter.preferences

import com.hiosdra.hreader.core.application.port.out.ReadingHistoryPreferences
import kotlinx.coroutines.flow.Flow

internal class ReadingHistoryPreferencesStore(
    private val storage: PreferenceStorage
) : ReadingHistoryPreferences {
    override fun isReadingHistoryEnabled(): Boolean =
        storage.value(ReadingHistoryPreferenceKeys.readingHistoryEnabled, true)

    override fun setReadingHistoryEnabled(enabled: Boolean) {
        storage.set(ReadingHistoryPreferenceKeys.readingHistoryEnabled, enabled)
    }

    override fun observeReadingHistoryEnabled(): Flow<Boolean> =
        storage.observeValue(ReadingHistoryPreferenceKeys.readingHistoryEnabled, true)
}
