package com.hiosdra.hreader.core.application.usecase.settings

import com.hiosdra.hreader.core.application.port.out.BackendSessionStore
import com.hiosdra.hreader.core.application.port.out.LocalNetworkAccess

class LocalNetworkAccessUseCase(
    private val access: LocalNetworkAccess,
    private val session: BackendSessionStore
) {
    suspend fun isMissingFor(serverUrl: String): Boolean = access.isMissingFor(serverUrl)

    suspend fun isMissingForConfiguredServer(): Boolean {
        val configuration = session.getBackendConfiguration()
        return access.isMissingFor(configuration.serverUrlFor(configuration.backendType))
    }
}
