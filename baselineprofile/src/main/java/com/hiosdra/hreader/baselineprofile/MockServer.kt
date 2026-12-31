package com.hiosdra.hreader.baselineprofile

import android.graphics.Color
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

internal object MockServer {
    const val ADDRESS = "http://127.0.0.1:8765"
    const val SECURE_ADDRESS = "https://127.0.0.1:8766"
    const val USERNAME = "demo"
    val OFFLINE_PICTURE_COLOR = Color.rgb(43, 71, 53)
    const val TOKEN = "hreader-demo-token"
    private const val TIMEOUT_MILLIS = 120_000L
    private const val POLL_MILLIS = 500L

    fun reset() {
        request("/mock/reset")
    }

    fun awaitRead(entryId: Long) = await("read", entryId)

    fun awaitContentFetched(entryId: Long) = await("content_fetched", entryId)

    fun awaitPageFetched(entryId: Long) = await("page_fetched", entryId)

    fun awaitImageFetched(entryId: Long) = await("image_fetched", entryId)

    fun isRead(entryId: Long): Boolean = entryId in ids("read")

    private fun await(key: String, entryId: Long) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (entryId !in ids(key)) {
            check(System.currentTimeMillis() < deadline) { "The server never reported $entryId as $key: ${ids(key)}" }
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun ids(key: String): List<Long> {
        val values = JSONObject(request("/mock/state")).getJSONArray(key)
        return List(values.length(), values::getLong)
    }

    private fun request(path: String): String {
        val connection = URL(ADDRESS + path).openConnection() as HttpURLConnection
        return try {
            connection.inputStream.bufferedReader().readText()
        } finally {
            connection.disconnect()
        }
    }
}
