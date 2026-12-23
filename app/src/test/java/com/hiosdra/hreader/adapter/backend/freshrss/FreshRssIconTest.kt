package com.hiosdra.hreader.adapter.backend.freshrss

import com.hiosdra.hreader.adapter.backend.common.ServerConfig
import com.hiosdra.hreader.adapter.backend.freshrss.dto.Subscription
import com.hiosdra.hreader.adapter.backend.freshrss.dto.SubscriptionListResponse
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class FreshRssIconTest {
    @Test
    fun `icons are requested from the configured server only`() = runBlocking {
        val requested = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requested += chain.request().url.toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(byteArrayOf(1, 2).toResponseBody()).build()
        }.build()
        val config = mockk<ServerConfig>()
        every { config.googleReaderBaseUrl() } returns "http://192.168.1.5:8080/rss/api/greader.php/".toHttpUrl()
        val api = mockk<FreshRssApiService>()
        coEvery { api.getSubscriptions(any()) } returns SubscriptionListResponse(
            listOf(
                Subscription(id = "feed/4", iconUrl = "https://public.example.com/f.php?h=abc123"),
                Subscription(id = "feed/5", iconUrl = "https://elsewhere.example.com/favicon.ico")
            )
        )
        val backend = FreshRssBackend(api, mockk(), client, config)

        val sources = backend.getFeedIconSources()
        assertEquals(mapOf(4L to "h=abc123"), sources)
        assertEquals(listOf<Byte>(1, 2), backend.fetchFeedIcon(sources.getValue(4L))?.toList())
        assertEquals(listOf("http://192.168.1.5:8080/rss/f.php?h=abc123"), requested)
    }
}
