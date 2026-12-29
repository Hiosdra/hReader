package com.hiosdra.hreader.adapter.system

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class LocalNetworkAccessAdapterTest {
    private val names = mapOf(
        "nas.example.com" to "192.168.1.20",
        "rss.example.com" to "93.184.216.34"
    )

    @Test
    fun `only servers on the local network need access`() {
        mapOf(
            "http://192.168.1.20:8080" to true,
            "https://10.0.0.5/freshrss" to true,
            "172.20.1.1" to true,
            "http://169.254.3.4" to true,
            "http://100.101.102.103" to true,
            "http://[fd00::1]:8080" to true,
            "http://[fe80::1]" to true,
            "https://nas.example.com" to true,
            "https://freshrss.local" to true,
            "https://rss.example.com" to false,
            "https://[2606:2800:220:1::1]" to false,
            "http://127.0.0.1:8765" to false,
            "http://100.128.0.1" to false,
            "https://unknown.example.com" to false,
            "" to false
        ).forEach { (url, expected) -> assertEquals(url, expected, isMissing(url)) }
    }

    @Test
    fun `nothing is missing once access is granted`() {
        assertEquals(false, isMissing("http://192.168.1.20", permissionMissing = false))
    }

    private fun isMissing(url: String, permissionMissing: Boolean = true): Boolean = runBlocking {
        LocalNetworkAccessAdapter(
            isPermissionMissing = { permissionMissing },
            resolveHost = { host ->
                val address = names[host] ?: host.takeIf { it.first().isDigit() || ':' in it }
                listOf(InetAddress.getByName(address ?: throw UnknownHostException(host)))
            }
        ).isMissingFor(url)
    }
}
