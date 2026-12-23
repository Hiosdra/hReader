package com.hiosdra.hreader.core.application.content

import com.hiosdra.hreader.core.domain.model.FeedContentFinding
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedContentAssessorTest {
    private val article = "<p>${"Full sentence of the article. ".repeat(60)}</p>"
    private val teaser = FeedContentSample("<p>${"Full sentence of the article. ".repeat(9)}</p>", article)
    private val complete = FeedContentSample(article, article)
    private val comic = FeedContentSample(
        "<img src=\"https://example.com/comic.png\">",
        (1..12).joinToString("") { "<a href=\"/$it\">Page $it</a> " }
    )

    @Test
    fun `short feed entries recommend full pages`() {
        val assessment = assessFeedContent(List(4) { teaser })

        assertEquals(FeedContentMode.FULL_ARTICLE, assessment?.recommendedMode)
        assertEquals(15, assessment?.feedSharePercent)
        assertEquals(4, assessment?.sampleCount)
    }

    @Test
    fun `complete feed entries recommend the feed`() {
        val assessment = assessFeedContent(listOf(complete, complete, teaser))

        assertEquals(FeedContentFinding.COMPLETE, assessment?.finding)
        assertEquals(FeedContentMode.FEED_ONLY, assessment?.recommendedMode)
    }

    @Test
    fun `comics recommend the feed`() {
        assertEquals(FeedContentFinding.PICTURES, assessFeedContent(List(3) { comic })?.finding)
    }

    @Test
    fun `few or conflicting samples give no recommendation`() {
        assertNull(assessFeedContent(List(2) { teaser }))
        assertNull(assessFeedContent(listOf(teaser, teaser, complete, complete)))
    }

    @Test
    fun `short blocked pages do not make the feed look incomplete`() {
        val blocked = FeedContentSample("<p>A short summary.</p>", "<p>${"Access denied. ".repeat(40)}</p>")

        assertNull(assessFeedContent(List(3) { blocked }))
    }

    @Test
    fun `a truncated page does not make a short feed look complete`() {
        val truncated = FeedContentSample("<p>${"Teaser text. ".repeat(30)}</p>", "<p>Read more</p>")

        assertNull(assessFeedContent(List(3) { truncated }))
    }
}
