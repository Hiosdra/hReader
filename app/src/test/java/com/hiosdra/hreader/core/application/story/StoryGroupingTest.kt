package com.hiosdra.hreader.core.application.story

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.math.sqrt

class StoryGroupingTest {
    private val start = Instant.parse("2026-12-01T08:00:00Z")

    @Test
    fun `the same story from two feeds becomes one group`() {
        val links = groupStories(
            listOf(
                embedding(1, "verge", vector(1f, 0.1f)),
                embedding(2, "authority", vector(1f, 0.12f)),
                embedding(3, "authority", vector(0f, 1f))
            )
        )

        assertEquals(setOf(1L, 2L), links.map { it.entryId }.toSet())
        assertTrue(links.all { it.storyId == 1L })
    }

    @Test
    fun `articles from the same feed are never grouped together`() {
        val links = groupStories(
            listOf(embedding(1, "verge", vector(1f, 0f)), embedding(2, "verge", vector(1f, 0f)))
        )

        assertTrue(links.isEmpty())
    }

    @Test
    fun `articles published far apart are not grouped`() {
        val links = groupStories(
            listOf(
                embedding(1, "verge", vector(1f, 0f)),
                embedding(2, "authority", vector(1f, 0f), hoursLater = 72)
            )
        )

        assertTrue(links.isEmpty())
    }

    @Test
    fun `an article published in between does not bridge articles far apart`() {
        val links = groupStories(
            listOf(
                embedding(1, "verge", vector(1f, 0f)),
                embedding(2, "authority", vector(1f, 0f), hoursLater = 36),
                embedding(3, "engadget", vector(1f, 0f), hoursLater = 72)
            )
        )

        val stories = links.groupBy { it.storyId }.values.map { group -> group.map { it.entryId }.toSet() }
        assertEquals(1, stories.size)
        assertEquals(2, stories.single().size)
        assertTrue(stories.single() != setOf(1L, 3L))
    }

    @Test
    fun `a group holds at most one article per feed`() {
        val links = groupStories(
            listOf(
                embedding(1, "verge", vector(1f, 0f)),
                embedding(2, "authority", vector(1f, 0.01f)),
                embedding(3, "verge", vector(1f, 0.02f))
            )
        )

        val feedsPerStory = links.groupBy { it.storyId }.values.map { group -> group.map { it.entryId }.toSet() }
        assertTrue(feedsPerStory.none { it.containsAll(listOf(1L, 3L)) })
    }

    @Test
    fun `chains of loosely related articles do not merge`() {
        val links = groupStories(
            listOf(
                embedding(1, "a", vector(1f, 0f)),
                embedding(2, "b", vector(1f, 0.75f)),
                embedding(3, "c", vector(1f, 1.6f))
            ),
            threshold = 0.8f
        )

        assertTrue(links.none { it.entryId == 1L } || links.none { it.entryId == 3L })
    }

    @Test
    fun `vectors are truncated and normalized`() {
        val normalized = truncateAndNormalize(floatArrayOf(3f, 4f, 12f), dimensions = 2)

        assertEquals(2, normalized.size)
        assertEquals(0.6f, normalized[0], 0.0001f)
        assertEquals(0.8f, normalized[1], 0.0001f)
    }

    @Test
    fun `story text combines title and preview within the limit`() {
        assertEquals("Title. Body", storyText("Title", " Body "))
        assertEquals("Title", storyText("Title", null))
        assertEquals(10, storyText("Title", "x".repeat(50), maxCharacters = 10).length)
    }

    private fun vector(x: Float, y: Float): FloatArray {
        val norm = sqrt(x * x + y * y)
        return floatArrayOf(x / norm, y / norm)
    }

    private fun embedding(id: Long, feed: String, vector: FloatArray, hoursLater: Long = 0) =
        StoryEmbedding(id, feed, start.plusSeconds(hoursLater * 3600), vector)
}
