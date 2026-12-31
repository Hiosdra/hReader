package com.hiosdra.hreader.core.application.usecase.story

import com.hiosdra.hreader.core.application.port.out.FakeSmartFeaturesPreferences
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.story.StoryArticle
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RelatedSourcesUseCaseTest {
    private val stories = mockk<StoryStore>()
    private val smartFeatures = FakeSmartFeaturesPreferences()
    private val useCase = RelatedSourcesUseCase(stories, smartFeatures)

    init {
        every { stories.observeStoryArticles(any()) } returns flowOf(listOf(article(1L), article(2L), article(3L)))
    }

    @Test
    fun `other sources leave out the article itself`() = runBlocking {
        assertEquals(listOf(1L, 3L), useCase.observeOtherSources(2L).first().map { it.id })
        assertEquals(listOf(1L, 2L, 3L), useCase.storyArticleIds(2L))
    }

    @Test
    fun `nothing is matched while smart features are off`() = runBlocking {
        smartFeatures.setSmartFeaturesEnabled(false)

        assertTrue(useCase.observeOtherSources(2L).first().isEmpty())
        assertEquals(listOf(2L), useCase.storyArticleIds(2L))
    }

    @Test
    fun `an article that left its story still opens alone`() = runBlocking {
        assertEquals(listOf(9L), useCase.storyArticleIds(9L))
    }

    private fun article(id: Long) = StoryArticle(id, "Article $id", id, "Feed $id", Instant.EPOCH, isRead = false)
}
