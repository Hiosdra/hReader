package com.hiosdra.hreader.presentation.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedPresentationTest {
    @Test
    fun `the first letter stands in for a missing icon`() {
        assertEquals("N", feedInitial("„niebezpiecznik”"))
        assertEquals("9", feedInitial("9to5Google"))
        assertEquals("•", feedInitial("—"))
    }

    @Test
    fun `wide windows leave equal margins beside the content`() {
        assertEquals(0.dp, readableMargin(411.dp))
        assertEquals(260.dp, readableMargin(1280.dp))
    }
}
