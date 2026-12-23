package com.hiosdra.hreader.core.application.briefing

import com.hiosdra.hreader.core.application.ai.GemmaModelStatus
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlayer
import com.hiosdra.hreader.core.application.port.out.ArticleTtsState
import com.hiosdra.hreader.core.application.port.out.BriefingSource
import com.hiosdra.hreader.core.application.port.out.GemmaModelGateway
import com.hiosdra.hreader.core.application.port.out.SpokenSection
import com.hiosdra.hreader.core.application.usecase.briefing.BriefingUseCase
import com.hiosdra.hreader.core.application.usecase.history.ReadingHistoryUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

class BriefingUseCaseTest {
    private val now = Instant.parse("2026-12-10T09:00:00Z")
    private val lead = BriefArticle(1, ItemKey("feed", "url"), "Science", "A discovery", now)
    private val source = mockk<BriefingSource>()
    private val history = mockk<ReadingHistoryUseCase>(relaxed = true)
    private val player = mockk<ArticleTtsPlayer>(relaxed = true)
    private val gateway = mockk<GemmaModelGateway>()
    private val useCase: BriefingUseCase

    init {
        every { player.state } returns MutableStateFlow(ArticleTtsState(articleId = 32, isPlaying = true))
        every { gateway.status } returns MutableStateFlow(GemmaModelStatus.Available)
        coEvery { source.dismissed(any()) } returns emptySet()
        coEvery { source.glances(any(), any()) } returns emptyList()
        coEvery { source.candidates(any(), 4L, any(), any()) } answers {
            val excluded = thirdArg<Set<ItemKey>>()
            listOf(lead).filterNot { it.key in excluded }
        }
        useCase = BriefingUseCase(source, history, mockk(), gateway, player, Clock.fixed(now, ZoneOffset.UTC))
    }

    @Test
    fun historyOffDoesNotLoadPersonalData() = runBlocking {
        every { history.isEnabled() } returns false
        val edition = useCase.edition(4)
        assertFalse(edition.personalized)
        assertEquals(lead, edition.picks.single().lead)
        coVerify(exactly = 0) { source.signals(any()) }
        coVerify(exactly = 0) { source.reviewed(any()) }
        coVerify(exactly = 0) { source.glances(any(), any()) }
    }

    @Test
    fun finishedEditionOnlySuppressesReviewedArticlesForOneDay() = runBlocking {
        every { history.isEnabled() } returns true
        coEvery { source.signals(any()) } returns emptyList()
        coEvery { source.reviewed(now.minusSeconds(86400)) } returns setOf(lead.key)
        assertEquals(emptyList<Pick>(), useCase.edition(4).picks)
        val sibling = lead.copy(id = 2)
        useCase.finish(listOf(Pick(lead, listOf(lead, sibling), Reason.COVERAGE)))
        verify { history.recordInteractions(setOf(1L, 2L), ArticleInteraction.BRIEF_REVIEWED) }
    }

    @Test
    fun filtersReviewedAndHiddenBeforeCollectingCandidates() = runBlocking {
        every { history.isEnabled() } returns true
        val known = ItemKey("feed", "known")
        val less = ItemKey("feed", "less")
        val reviewed = ItemKey("other", "reviewed")
        coEvery { source.reviewed(any()) } returns setOf(reviewed)
        coEvery { source.signals(any()) } returns emptyList()
        coEvery { source.dismissed(now.minusSeconds(180 * 86400L)) } returns setOf(known, less)
        useCase.edition(4)
        coVerify { source.candidates(now.minusSeconds(7 * 86400L), 4L, setOf(known, less, reviewed), any()) }
    }

    @Test
    fun promotionsStayOutOfPicksUntilTheReaderKeepsReadingThem() = runBlocking {
        every { history.isEnabled() } returns true
        coEvery { source.reviewed(any()) } returns emptySet()
        coEvery { source.signals(any()) } returns emptyList()
        val promotion = lead.copy(id = 9, key = ItemKey("feed", "deal"), title = "Save $80 on a watch")
        coEvery { source.candidates(any(), 4L, any(), any()) } returns listOf(lead, promotion)
        val edition = useCase.edition(4)
        assertEquals(listOf(lead), edition.picks.map { it.lead })
        assertEquals(listOf(promotion), edition.promotions)
        coEvery { source.signals(any()) } returns (1..3).map {
            Signal(ItemKey("feed", "read$it"), "Headphones are $it% off", now)
        }
        assertEquals(emptyList<BriefArticle>(), useCase.edition(4).promotions)
    }

    @Test
    fun skippedSourcesMoveDownInTheEdition() = runBlocking {
        every { history.isEnabled() } returns true
        coEvery { source.reviewed(any()) } returns emptySet()
        coEvery { source.signals(any()) } returns emptyList()
        val other = lead.copy(id = 2, key = ItemKey("read", "other"), title = "Another story")
        coEvery { source.candidates(any(), null, any(), any()) } returns listOf(lead, other)
        coEvery { source.glances(now.minusSeconds(60 * 86400L), now.minusSeconds(86400)) } returns
            (1..30).map { Glance(ItemKey("feed", "skipped$it"), "", now, false) } +
            (1..10).map { Glance(ItemKey("read", "opened$it"), "", now, true) }
        assertEquals(listOf(other, lead), useCase.edition(null).picks.map { it.lead })
    }

    @Test
    fun markingReadAndUndoingAreRecordedForEveryChangedArticle() = runBlocking {
        coEvery { source.markRead(setOf(1L)) } returns setOf(1L, 2L)
        coEvery { source.restoreUnread(any()) } returns Unit
        val changed = useCase.markRead(listOf(lead))
        verify { history.recordInteractions(setOf(1L, 2L), ArticleInteraction.MARKED_READ_IN_BULK) }
        useCase.restoreUnread(changed)
        verify { history.recordInteractions(setOf(1L, 2L), ArticleInteraction.MARKED_UNREAD) }
    }

    @Test
    fun briefingDoesNotStopOrPauseArticlePlayback() {
        useCase.togglePause()
        useCase.stop()
        verify(exactly = 0) { player.pause() }
        verify(exactly = 0) { player.stop() }
    }

    @Test
    fun eachStoryIsSpokenAsItsOwnSection() {
        val summarized = lead.copy(id = 2, title = "Foreign headline")
        val picks = listOf(lead, summarized).map { Pick(it, listOf(it), Reason.FRESH) }
        useCase.play("News", picks, mapOf(2L to "Streszczenie."))
        val language = Locale.getDefault().language
        verify {
            player.playSections(
                Long.MIN_VALUE, "News",
                listOf(
                    SpokenSection("News.", language),
                    SpokenSection("Science. A discovery."),
                    SpokenSection("Science. Streszczenie.", language)
                )
            )
        }
    }
}
