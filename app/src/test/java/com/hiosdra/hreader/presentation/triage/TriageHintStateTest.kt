package com.hiosdra.hreader.presentation.triage

import com.hiosdra.hreader.core.application.triage.FeedNoise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TriageHintStateTest {
    private val verge = FeedNoise(1L, "The Verge", 12)
    private val authority = FeedNoise(2L, "Android Authority", 4)
    private val quiet = FeedNoise(3L, "Quiet blog", 2)

    @Test
    fun `the overview suggests the noisiest feed`() {
        assertEquals(verge, TriageHintState(listOf(authority, verge, quiet)).hintFor(null))
    }

    @Test
    fun `a selected feed only suggests itself and only with enough noise`() {
        val state = TriageHintState(listOf(verge, authority, quiet))

        assertEquals(authority, state.hintFor(2L))
        assertNull(state.hintFor(3L))
    }

    @Test
    fun `a dismissed hint returns only when noise grows`() {
        val dismissed = TriageHintState(listOf(verge, authority), dismissed = mapOf(1L to 12))

        assertEquals(authority, dismissed.hintFor(null))
        assertEquals(
            verge.copy(count = 17),
            dismissed.copy(backlog = listOf(verge.copy(count = 17))).hintFor(1L)
        )
    }
}
