package com.hiosdra.hreader.presentation.settings

import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.text.UiText
import java.io.IOException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerConnectionProblemsTest {

    @Test
    fun `plain HTTP address is blocked when the policy forbids it`() {
        assertTrue(isBlockedCleartextUrl("http://192.168.1.5:8080") { false })
        assertTrue(isBlockedCleartextUrl(" HTTP://rss.local/miniflux") { false })
        assertTrue(isBlockedCleartextUrl("http://") { false })
    }

    @Test
    fun `plain HTTP address is accepted for a host the policy allows`() {
        assertFalse(isBlockedCleartextUrl("http://127.0.0.1:8765") { host -> host == "127.0.0.1" })
    }

    @Test
    fun `secure and scheme-less addresses are never blocked`() {
        assertFalse(isBlockedCleartextUrl("https://rss.example.com") { false })
        assertFalse(isBlockedCleartextUrl("rss.example.com") { false })
        assertFalse(isBlockedCleartextUrl("") { false })
    }

    @Test
    fun `certificate failure is explained even when it is wrapped`() {
        val failure = IOException("request failed", SSLHandshakeException("untrusted"))

        assertEquals(UiText.Resource(R.string.settings_connect_failed_secure), connectionFailureMessage(failure))
    }

    @Test
    fun `other failures keep the general message`() {
        assertEquals(
            UiText.Resource(R.string.settings_connect_failed),
            connectionFailureMessage(IOException("offline"))
        )
    }
}
