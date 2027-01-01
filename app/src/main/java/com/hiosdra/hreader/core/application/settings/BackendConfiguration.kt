package com.hiosdra.hreader.core.application.settings

import com.hiosdra.hreader.core.domain.model.BackendType

data class BackendConfiguration(
    val backendType: BackendType,
    val freshRssServerUrl: String = "",
    val freshRssUsername: String = "",
    val freshRssSecret: String = "",
    val minifluxServerUrl: String = "",
    val minifluxSecret: String = "",
    val demoReturnBackend: BackendType? = null
) {
    fun enterDemo(): BackendConfiguration =
        if (backendType == BackendType.DEMO) this else copy(backendType = BackendType.DEMO, demoReturnBackend = backendType)

    fun signedOut(): BackendConfiguration = when (backendType) {
        BackendType.DEMO -> copy(backendType = demoReturnBackend ?: BackendType.FRESHRSS, demoReturnBackend = null)
        BackendType.FRESHRSS -> copy(freshRssUsername = "", freshRssSecret = "")
        BackendType.MINIFLUX -> copy(freshRssUsername = "", minifluxSecret = "")
    }

    fun serverUrlFor(backendType: BackendType): String = when (backendType) {
        BackendType.DEMO -> ""
        BackendType.FRESHRSS -> freshRssServerUrl
        BackendType.MINIFLUX -> minifluxServerUrl
    }

    fun secretFor(backendType: BackendType): String = when (backendType) {
        BackendType.DEMO -> ""
        BackendType.FRESHRSS -> freshRssSecret
        BackendType.MINIFLUX -> minifluxSecret
    }
}
