package com.hiosdra.hreader.core.application.briefing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class BriefingTest {
    private val now = Instant.parse("2026-12-10T09:00:00Z")

    private fun article(id: Long, title: String = "Post $id", feed: String = "feed") =
        BriefArticle(id, ItemKey(feed, "url$id"), feed, title, now)

    private fun signal(title: String, response: Response? = null) =
        Signal(ItemKey("old", "link"), title, now.minusSeconds(3600), response)

    @Test
    fun coldStartIsFiniteAndBalancesSources() {
        val articles = (1L..20).map { article(it) } + article(30, "Research news", "science")
        val picks = selectBriefing(articles, emptyList(), now)
        assertEquals(10, picks.size)
        assertEquals("science", picks[1].lead.source)
        assertEquals(picks, selectBriefing(articles, emptyList(), now))
    }

    @Test
    fun groupsLinkedStoriesAndLexicalDuplicatesWithoutLosingPerspectives() {
        val first = article(1, "Kotlin releases native compiler today").copy(storyId = 8)
        val second = article(2, "Premiera kompilatora", "polish").copy(storyId = 8)
        val third = article(3, "Kotlin releases native compiler today!", "tech")
        val story = selectBriefing(listOf(first, second, third), emptyList(), now).single()
        assertEquals(listOf(first, second, third), story.sources)
        assertEquals(Reason.COVERAGE, story.reason)
    }

    @Test
    fun repeatingHeadlinesOnDifferentDaysStaySeparate() {
        val first = article(1, "Morning news")
        val older = article(2, first.title).copy(published = now.minusSeconds(200000))
        assertEquals(2, selectBriefing(listOf(first, older), emptyList(), now).size)
    }

    @Test
    fun ranksAnUpdateAboveARepeatAndShowsWhatWasRead() {
        val before = signal("Android 18 rollout starts today")
        val repeat = article(1, before.title)
        val changed = article(2, "Android 18 rollout suspended after failures")
        val pick = selectBriefing(listOf(repeat, changed), listOf(before), now).first()
        assertEquals(changed, pick.lead)
        assertEquals(before.title, pick.previous)
        assertEquals(Reason.UPDATE, pick.reason)
    }

    @Test
    fun linkedStoryCanBringNewFactsWithDifferentWording() {
        val old = signal("Storm over mainland").copy(storyId = 5)
        val item = article(1, "Ferries cancelled until Monday").copy(storyId = 5)
        val pick = selectBriefing(listOf(item), listOf(old), now).single()
        assertEquals(Reason.UPDATE, pick.reason)
        assertEquals(old.title, pick.previous)
    }

    @Test
    fun similarTopicReadLaterKeepsAnOlderArticleInTheBriefing() {
        val vector = floatArrayOf(1f, 0f)
        val read = signal("Kotlin compiler internals explained").copy(vector = vector)
        val item = article(1, "Writing faster build plugins").copy(vector = vector, published = now.minusSeconds(3 * 86400L))
        val pick = selectBriefing(listOf(item), listOf(read), now).single()
        assertEquals(Reason.INTEREST, pick.reason)
        assertEquals(null, pick.previous)
    }

    @Test
    fun similarTopicPublishedLaterIsNotCalledAnUpdate() {
        val vector = floatArrayOf(1f, 0f)
        val read = signal("Kotlin compiler internals explained").copy(vector = vector)
        val item = article(1, "Writing faster build plugins").copy(vector = vector)
        assertEquals(Reason.INTEREST, selectBriefing(listOf(item), listOf(read), now).single().reason)
    }

    @Test
    fun olderCoverageOfAReadStoryStaysHidden() {
        val read = signal("Storm over mainland").copy(storyId = 5)
        val item = article(1, "Ferries cancelled").copy(storyId = 5, published = now.minusSeconds(2 * 86400L))
        assertTrue(selectBriefing(listOf(item), listOf(read), now).isEmpty())
    }

    @Test
    fun differentFactsInSimilarHeadlinesStaySeparate() {
        val price = article(1, "Samsung Galaxy S27 price leaks ahead of launch")
        val camera = article(2, "Samsung Galaxy S27 camera leaks ahead of launch", "other")
        assertEquals(2, selectBriefing(listOf(price, camera), emptyList(), now).size)
    }

    @Test
    fun inflectedHeadlinesAreTheSameStory() {
        val one = article(1, "Allegro zmienia zasady darmowych dostaw przed świętami")
        val two = article(2, "Allegro zmieniło zasady darmowych dostaw przed świętami", "other")
        assertEquals(2, selectBriefing(listOf(one, two), emptyList(), now).single().sources.size)
    }

    @Test
    fun feedbackAffectsRelatedArticlesEvenWithoutAVector() {
        val choice = signal("Kotlin types", Response.MORE)
        val first = article(1, "Unrelated news")
        val second = article(2, "Kotlin coroutines")
        val articles = listOf(first, second)
        assertEquals(second, selectBriefing(articles, listOf(choice), now).first().lead)
        assertEquals(first, selectBriefing(articles, listOf(choice.copy(response = Response.LESS)), now).first().lead)
    }

    @Test
    fun knownHidesOnlyTheChosenIdentityAndDoesNotPromoteItsTopic() {
        val item = article(1)
        val known = signal(item.title, Response.KNOWN).copy(key = item.key)
        assertTrue(selectBriefing(listOf(item), listOf(known), now).isEmpty())
        assertEquals(1, selectBriefing(listOf(item), emptyList(), now).size)
    }

    @Test
    fun oneSemanticSignalIsEnoughAndDiscoveryHasRoom() {
        val vector = floatArrayOf(1f, 0f)
        val interest = signal("Compilers", Response.MORE).copy(vector = vector)
        val matching = (1L..8).map { article(it, "Kotlin $it", "old").copy(vector = vector) }
        val new = article(12, "Astronomy", "stars")
        val picks = selectBriefing(matching + new, listOf(interest), now)
        assertEquals(Reason.INTEREST, picks.first().reason)
        assertEquals(Reason.DISCOVERY, picks[4].reason)
        assertEquals(new, picks[4].lead)
    }
}
