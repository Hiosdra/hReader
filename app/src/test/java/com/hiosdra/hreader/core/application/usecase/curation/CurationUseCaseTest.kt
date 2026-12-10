package com.hiosdra.hreader.core.application.usecase.curation

import com.hiosdra.hreader.core.application.curation.FeedTitleSample
import com.hiosdra.hreader.core.application.curation.InMemoryCurationStore
import com.hiosdra.hreader.core.application.curation.SuggestedMuteRule
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class CurationUseCaseTest {
    private val now = Instant.parse("2026-12-02T06:00:00Z")
    private val feedUrl = "https://tech.example/feed"
    private val store = InMemoryCurationStore()
    private val articles = mockk<CurationArticleSource>(relaxed = true) {
        coEvery { keptArticleUrls() } returns emptySet()
    }
    private val assistant = mockk<CurationAssistant>()
    private val history = mockk<ReadingHistoryStore>(relaxed = true)
    private val useCase = CurationUseCase(store, articles, assistant, history, Clock.fixed(now, ZoneOffset.UTC))

    private val samples = List(12) { index -> sample(index, "Phone review number $index") } +
        List(8) { index -> sample(100 + index, "Headphones drop to a record low $index") }

    @Test
    fun `suggestions that never touch opened articles become proposals`() = runBlocking {
        coEvery { articles.titlesSince(any(), any()) } returns samples
        coEvery { history.openedArticleUrls(any()) } returns setOf(samples.first().url)
        coEvery { assistant.suggestMuteRules(any(), any()) } returns Result.success(
            listOf(SuggestedMuteRule("Deals", listOf("record low"), "Price drops you skip"))
        )

        val result = useCase.suggestMuteRules()

        assertEquals(CurationRunResult.Completed(1), result)
        val proposal = store.current().proposals.single()
        assertEquals(8, proposal.matchingCount)
        assertEquals(20, proposal.sampleSize)
        assertEquals(listOf("record low"), proposal.keywords)
        assertEquals(now, store.current().lastSuggestionRunAt)
    }

    @Test
    fun `suggestions matching an opened article or too few titles are dropped`() = runBlocking {
        coEvery { articles.titlesSince(any(), any()) } returns samples
        coEvery { history.openedArticleUrls(any()) } returns setOf(samples.first().url)
        coEvery { assistant.suggestMuteRules(any(), any()) } returns Result.success(
            listOf(
                SuggestedMuteRule("Reviews", listOf("review"), ""),
                SuggestedMuteRule("Rare", listOf("record low 1"), "")
            )
        )

        useCase.suggestMuteRules()

        assertTrue(store.current().proposals.isEmpty())
    }

    @Test
    fun `suggestions matching an article kept from noise are dropped`() = runBlocking {
        coEvery { articles.titlesSince(any(), any()) } returns samples
        coEvery {
            history.interactedArticleUrls(ArticleInteraction.KEPT_FROM_NOISE, any())
        } returns setOf(samples.last().url)
        coEvery { assistant.suggestMuteRules(any(), any()) } returns Result.success(
            listOf(SuggestedMuteRule("Deals", listOf("record low"), ""))
        )

        useCase.suggestMuteRules()

        assertTrue(store.current().proposals.isEmpty())
    }

    @Test
    fun `suggestions matching an article kept in triage are dropped even without reading history`() = runBlocking {
        coEvery { articles.titlesSince(any(), any()) } returns samples
        coEvery { articles.keptArticleUrls() } returns setOf(samples.last().url)
        coEvery { assistant.suggestMuteRules(any(), any()) } returns Result.success(
            listOf(SuggestedMuteRule("Deals", listOf("record low"), ""))
        )

        useCase.suggestMuteRules()

        assertTrue(store.current().proposals.isEmpty())
    }

    @Test
    fun `rejected suggestions are not proposed again`() = runBlocking {
        coEvery { articles.titlesSince(any(), any()) } returns samples
        coEvery { assistant.suggestMuteRules(any(), any()) } returns Result.success(
            listOf(SuggestedMuteRule("Deals", listOf("record low"), ""))
        )
        useCase.suggestMuteRules()
        useCase.rejectProposal(store.current().proposals.single().id)

        useCase.suggestMuteRules()

        assertTrue(store.current().proposals.isEmpty())
    }

    @Test
    fun `accepting a proposal saves the rule and mutes matching unread articles`() = runBlocking {
        coEvery { articles.titlesSince(any(), any()) } returns samples
        coEvery { assistant.suggestMuteRules(any(), any()) } returns Result.success(
            listOf(SuggestedMuteRule("Deals", listOf("record low"), ""))
        )
        coEvery { articles.markMatchingUnreadAsRead(feedUrl, listOf("record low")) } returns 8
        useCase.suggestMuteRules()

        val muted = useCase.acceptProposal(store.current().proposals.single().id)

        assertEquals(8, muted)
        assertEquals("Deals", store.current().rules.single().name)
        assertTrue(store.current().proposals.isEmpty())
    }

    @Test
    fun `quiet feeds produce no suggestions and are not sent to the model`() = runBlocking {
        coEvery { articles.titlesSince(any(), any()) } returns samples.take(5)

        assertEquals(CurationRunResult.NotEnoughArticles, useCase.suggestMuteRules())
        coVerify(exactly = 0) { assistant.suggestMuteRules(any(), any()) }
    }

    @Test
    fun `suggestions are due again a week after the last run`() {
        assertTrue(useCase.suggestionsAreDue())
        store.update { it.copy(lastSuggestionRunAt = now.minusSeconds(60)) }
        assertFalse(useCase.suggestionsAreDue())
        store.update { it.copy(lastSuggestionRunAt = now.minusSeconds(7 * 24 * 3600L)) }
        assertTrue(useCase.suggestionsAreDue())
    }

    private fun sample(index: Int, title: String) = FeedTitleSample(
        entryId = index.toLong(),
        feedUrl = feedUrl,
        feedTitle = "Tech",
        url = "https://tech.example/$index",
        title = title,
        publishedAt = now.minusSeconds(index * 60L)
    )
}
