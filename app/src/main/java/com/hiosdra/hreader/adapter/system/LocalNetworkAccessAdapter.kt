package com.hiosdra.hreader.adapter.system

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.hiosdra.hreader.adapter.persistence.normalizedConfiguredHost
import com.hiosdra.hreader.core.application.port.out.LocalNetworkAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress

class LocalNetworkAccessAdapter internal constructor(
    private val isPermissionMissing: () -> Boolean,
    private val resolveHost: (String) -> List<InetAddress>
) : LocalNetworkAccess {
    constructor(context: Context) : this(
        isPermissionMissing = {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) !=
                PackageManager.PERMISSION_GRANTED
        },
        resolveHost = { host -> InetAddress.getAllByName(host).toList() }
    )

    override suspend fun isMissingFor(serverUrl: String): Boolean {
        if (!isPermissionMissing()) return false
        val host = normalizedConfiguredHost(serverUrl)?.trim('[', ']') ?: return false
        if (host.endsWith(MULTICAST_DNS_SUFFIX)) return true
        return withContext(Dispatchers.IO) {
            runCatching { resolveHost(host) }.getOrDefault(emptyList()).any { it.isOnLocalNetwork() }
        }
    }

    private companion object {
        const val MULTICAST_DNS_SUFFIX = ".local"
    }
}

internal fun InetAddress.isOnLocalNetwork(): Boolean {
    if (isLoopbackAddress || isAnyLocalAddress) return false
    if (isSiteLocalAddress || isLinkLocalAddress) return true
    val first = address[0].toInt() and 0xff
    val second = address[1].toInt() and 0xff
    return if (address.size == IPV4_BYTES) first == 100 && second in 64..127 else first and 0xfe == 0xfc
}

private const val IPV4_BYTES = 4
