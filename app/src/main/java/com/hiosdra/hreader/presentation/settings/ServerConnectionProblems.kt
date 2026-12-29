package com.hiosdra.hreader.presentation.settings

import android.security.NetworkSecurityPolicy
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.text.UiText
import java.net.URI
import javax.net.ssl.SSLException

private const val CLEARTEXT_PREFIX = "http://"

internal fun isBlockedCleartextUrl(serverUrl: String, isCleartextPermitted: (String) -> Boolean): Boolean {
    val url = serverUrl.trim()
    if (!url.startsWith(CLEARTEXT_PREFIX, ignoreCase = true)) return false
    val host = runCatching { URI(url).host }.getOrNull().orEmpty()
    return !isCleartextPermitted(host)
}

internal fun isCleartextPermitted(host: String): Boolean {
    val policy = NetworkSecurityPolicy.getInstance()
    return if (host.isEmpty()) policy.isCleartextTrafficPermitted else policy.isCleartextTrafficPermitted(host)
}

internal fun connectionFailureMessage(failure: Throwable?, lacksLocalNetworkAccess: Boolean = false): UiText {
    if (lacksLocalNetworkAccess) return UiText.Resource(R.string.settings_connect_failed_local_network)
    val isUntrustedConnection = generateSequence(failure) { it.cause }.any { it is SSLException }
    return UiText.Resource(
        if (isUntrustedConnection) R.string.settings_connect_failed_secure else R.string.settings_connect_failed
    )
}
