package com.hiosdra.hreader.core.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnclosureTest {
    @Test
    fun `an image is recognised by a full type and by the bare medium FreshRSS sends`() {
        assertTrue(Enclosure("https://example.com/a.jpg", "image/jpeg").isImage)
        assertTrue(Enclosure("https://example.com/a", "image").isImage)
        assertFalse(Enclosure("https://example.com/a.mp3", "audio/mpeg").isImage)
        assertFalse(Enclosure("https://example.com/a", null).isImage)
    }
}
