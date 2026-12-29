package com.hiosdra.hreader.core.application.port.out

interface LocalNetworkAccess {
    suspend fun isMissingFor(serverUrl: String): Boolean
}
