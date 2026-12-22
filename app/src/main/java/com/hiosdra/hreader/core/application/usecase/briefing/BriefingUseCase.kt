package com.hiosdra.hreader.core.application.usecase.briefing

import com.hiosdra.hreader.core.application.ai.GemmaModelStatus
import com.hiosdra.hreader.core.application.briefing.BriefArticle
import com.hiosdra.hreader.core.application.briefing.Pick
import com.hiosdra.hreader.core.application.briefing.Response
import com.hiosdra.hreader.core.application.briefing.Signal
import com.hiosdra.hreader.core.application.briefing.isPromotion
import com.hiosdra.hreader.core.application.briefing.selectBriefing
import com.hiosdra.hreader.core.application.briefing.spokenStory
import com.hiosdra.hreader.core.application.briefing.welcomePromotions
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlayer
import com.hiosdra.hreader.core.application.port.out.BriefWriter
import com.hiosdra.hreader.core.application.port.out.BriefingSource
import com.hiosdra.hreader.core.application.port.out.GemmaModelGateway
import com.hiosdra.hreader.core.application.port.out.SpokenSection
import com.hiosdra.hreader.core.application.usecase.history.ReadingHistoryUseCase
import java.time.Clock
import java.time.Duration
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private const val BRIEF_AUDIO_ID = Long.MIN_VALUE

internal data class Edition(
    val picks: List<Pick>,
    val saved: List<BriefArticle>,
    val personalized: Boolean,
    val canSummarize: Boolean,
    val promotions: List<BriefArticle> = emptyList()
)

internal data class Playback(
    val active: Boolean = false,
    val paused: Boolean = false,
    val error: String? = null,
    val story: Int? = null
)

internal class BriefingUseCase(
    private val source: BriefingSource,
    private val history: ReadingHistoryUseCase,
    private val writer: BriefWriter,
    private val model: GemmaModelGateway,
    private val player: ArticleTtsPlayer,
    private val clock: Clock = Clock.systemUTC()
) {
    suspend fun edition(feedId: Long?): Edition = withContext(Dispatchers.Default) {
        history.awaitPendingWrites()
        val now = clock.instant()
        val enabled = history.isEnabled()
        val remembered = now.minus(Duration.ofDays(180))
        val signals = if (enabled) source.signals(remembered) else emptyList()
        val saved = source.saved()
        val excluded = saved.mapTo(hashSetOf()) { it.key }
        if (enabled) excluded += source.dismissed(remembered) + source.reviewed(now.minus(Duration.ofHours(24)))
        val welcomePromotions = signals.welcomePromotions()
        val setAside: (BriefArticle) -> Boolean = { !welcomePromotions && isPromotion(it.title, it.preview) }
        val (promotions, articles) = source.candidates(now.minus(Duration.ofDays(7)), feedId, excluded, setAside)
            .partition(setAside)
        val savedSignals = if (enabled) saved.take(50).map {
            Signal(it.key, it.title, it.published, Response.MORE, it.vector)
        } else emptyList()
        Edition(
            selectBriefing(articles, (signals + savedSignals).distinctBy { it.key }, now),
            saved, enabled, model.status.value == GemmaModelStatus.Available, promotions
        )
    }

    fun respond(pick: Pick, response: Response) {
        val event = when (response) {
            Response.MORE -> ArticleInteraction.BRIEF_MORE
            Response.LESS -> ArticleInteraction.BRIEF_LESS
            Response.KNOWN -> ArticleInteraction.BRIEF_KNOWN
            Response.RESET -> ArticleInteraction.BRIEF_RESET
        }
        val targets = if (response == Response.MORE) listOf(pick.lead) else pick.sources
        history.recordInteractions(targets.mapTo(mutableSetOf()) { it.id }, event)
    }

    fun finish(picks: List<Pick>) {
        val ids = picks.flatMap { it.sources }.mapTo(mutableSetOf()) { it.id }
        history.recordInteractions(ids, ArticleInteraction.BRIEF_REVIEWED)
    }

    fun opened(id: Long) = history.recordInteraction(id, ArticleInteraction.BRIEF_OPENED)

    suspend fun save(article: BriefArticle, keep: Boolean) {
        source.save(article, keep)
        if (keep) history.recordInteraction(article.id, ArticleInteraction.BRIEF_SAVED)
    }

    suspend fun markRead(articles: List<BriefArticle>): Set<Long> =
        source.markRead(articles.mapTo(mutableSetOf()) { it.id }).also {
            history.recordInteractions(it, ArticleInteraction.MARKED_READ_IN_BULK)
        }

    suspend fun restoreUnread(ids: Set<Long>) {
        source.restoreUnread(ids)
        history.recordInteractions(ids, ArticleInteraction.MARKED_UNREAD)
    }

    suspend fun summarize(pick: Pick) = writer.summarize(pick).getOrNull()

    val playback = player.state.map {
        if (it.articleId == BRIEF_AUDIO_ID) Playback(
            it.isPlaying || it.isPreparing || it.isPaused, it.isPaused, it.error, (it.paragraphIndex - 1).takeIf { story -> story >= 0 }
        )
        else Playback()
    }

    fun play(title: String, picks: List<Pick>, summaries: Map<Long, String>): String? {
        val language = Locale.getDefault().language
        val stories = picks.map { spokenStory(it, summaries[it.lead.id], language) }
        player.playSections(BRIEF_AUDIO_ID, title, listOf(SpokenSection("$title.", language)) + stories)
        return player.state.value.error
    }

    fun nextStory() {
        if (player.state.value.articleId == BRIEF_AUDIO_ID) player.skipToNextParagraph()
    }

    fun previousStory() {
        if (player.state.value.articleId == BRIEF_AUDIO_ID) player.skipToPreviousParagraph()
    }

    fun togglePause() {
        if (player.state.value.articleId != BRIEF_AUDIO_ID) return
        if (player.state.value.isPaused) player.resume() else player.pause()
    }

    fun stop() {
        if (player.state.value.articleId == BRIEF_AUDIO_ID) player.stop()
    }
}
