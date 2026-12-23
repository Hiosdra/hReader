package com.hiosdra.hreader.core.application.port.out

import kotlinx.coroutines.flow.StateFlow

interface FeedIconStore {
    val icons: StateFlow<Map<Long, String>>

    suspend fun refresh()

    suspend fun clear()
}
