package com.hiosdra.hreader.adapter.persistence

import android.util.Log
import com.hiosdra.hreader.core.application.port.out.BackendIdentity
import com.hiosdra.hreader.core.application.port.out.CacheStore
import com.hiosdra.hreader.core.application.port.out.PreferenceWriteBarrier
import com.hiosdra.hreader.core.application.port.out.SyncHealthStore
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

internal class CacheOwnershipCoordinator(
    private val dataCleaner: CacheDataCleaner,
    private val preferences: SyncPreferences,
    private val syncHealth: SyncHealthStore,
    private val backendIdentity: BackendIdentity,
    private val preferenceWrites: PreferenceWriteBarrier,
    private val repairScope: CoroutineScope? = null
) : CacheStore {
    private val ownerMutex = Mutex()
    private val repairScheduled = AtomicBoolean(false)

    override suspend fun ensureCacheOwner(): Boolean = ownerMutex.withLock {
        preferenceWrites.awaitReady()
        if (preferences.isCacheCleanupPending()) {
            clearBackendDataLocked()
        }

        val ownerKey = backendIdentity.cacheOwnerKey()
        val storedOwner = preferences.getCacheOwnerKey()
        if (storedOwner.isBlank()) {
            preferences.setCacheOwnerKey(ownerKey)
            preferenceWrites.awaitWrites()
            scheduleOrRunRepair()
            return@withLock false
        }
        if (storedOwner == ownerKey) {
            scheduleOrRunRepair()
            return@withLock false
        }

        clearBackendDataLocked()
        preferences.setCacheOwnerKey(ownerKey)
        preferenceWrites.awaitWrites()
        true
    }

    override suspend fun ensureCacheOwnerWhenConfigured(): Boolean =
        if (backendIdentity.isComplete()) ensureCacheOwner() else false

    override suspend fun clearBackendData() = ownerMutex.withLock {
        clearBackendDataLocked()
    }

    private suspend fun scheduleOrRunRepair() {
        val scope = repairScope
        if (scope == null) {
            dataCleaner.repair()
            return
        }
        if (!repairScheduled.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            runCatchingCancellable { dataCleaner.repair() }
                .onFailure { error ->
                    repairScheduled.set(false)
                    Log.w(TAG, "Deferred cache repair failed: ${error.message}")
                }
        }
    }

    private suspend fun clearBackendDataLocked() {
        preferences.setCacheCleanupPending(true)
        preferenceWrites.awaitWrites()
        dataCleaner.clearAll()
        preferences.setCacheOwnerKey("")
        preferences.setLastSyncTimestamp(0L)
        preferences.setLastFullSyncTimestamp(0L)
        preferences.clearSyncCheckpoint()
        syncHealth.clear()
        preferenceWrites.awaitWrites()
        preferences.setCacheCleanupPending(false)
        preferenceWrites.awaitWrites()
    }

    private companion object {
        const val TAG = "CacheOwnership"
    }
}
