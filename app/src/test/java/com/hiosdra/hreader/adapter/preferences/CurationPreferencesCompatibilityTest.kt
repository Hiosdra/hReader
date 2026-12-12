package com.hiosdra.hreader.adapter.preferences

import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CurationPreferencesCompatibilityTest {
    @Test
    fun `old settings retain mute rules and forget obsolete summaries on rewrite`() {
        val adapter = Moshi.Builder().build().adapter(CurationStateJson::class.java)
        val old = """
            {
              "digests":[{"topics":[{"title":"Old headline"}]}],
              "rules":[{"id":"r","feedUrl":"https://example.com","feedTitle":"Feed",
                        "name":"Offers","keywords":["offer"],"createdAt":0}],
              "rejectedRuleKeys":["ignored"],
              "lastSuggestionRunAt":1234
            }
        """.trimIndent()

        val state = requireNotNull(adapter.fromJson(old))
        assertEquals(listOf("offer"), state.rules.single().keywords)
        assertEquals(listOf("ignored"), state.rejectedRuleKeys)
        assertEquals(1234L, state.lastSuggestionRunAt)
        assertFalse(adapter.toJson(state).contains("digests"))
    }
}
