package com.hiosdra.hreader.core.application.port.out

import kotlinx.coroutines.flow.Flow

interface SmartFeaturesPreferences {
    suspend fun readSmartFeaturesEnabled(): Boolean
    fun areSmartFeaturesEnabled(): Boolean
    fun setSmartFeaturesEnabled(enabled: Boolean)
    fun observeSmartFeaturesEnabled(): Flow<Boolean>
}
