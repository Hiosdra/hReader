package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.sync.SyncMode

interface OfflineImageStore {
    suspend fun retryUnavailableImages()
    suspend fun downloadMissingImages(
        syncMode: SyncMode,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    )
}
