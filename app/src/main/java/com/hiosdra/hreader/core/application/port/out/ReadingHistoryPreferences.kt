package com.hiosdra.hreader.core.application.port.out

import kotlinx.coroutines.flow.Flow

interface ReadingHistoryPreferences {
    fun isReadingHistoryEnabled(): Boolean
    fun setReadingHistoryEnabled(enabled: Boolean)
    fun observeReadingHistoryEnabled(): Flow<Boolean>
}
