package com.hiosdra.hreader.presentation.briefing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.core.application.briefing.BriefArticle
import com.hiosdra.hreader.core.application.briefing.Pick
import com.hiosdra.hreader.core.application.briefing.Response
import com.hiosdra.hreader.core.application.usecase.briefing.BriefingUseCase
import com.hiosdra.hreader.core.application.usecase.briefing.Edition
import com.hiosdra.hreader.core.application.usecase.briefing.Playback
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private fun String.excerpt(): String {
    if (length <= 240) return this
    val cut = lastIndexOf(' ', startIndex = 240).takeIf { it > 160 } ?: 240
    return take(cut) + "…"
}

internal enum class ReadGroup { PROMOTIONS, PICKS }

internal data class BriefState(
    val edition: Edition? = null,
    val failed: Boolean = false,
    val responses: Map<Long, Response> = emptyMap(),
    val summaries: Map<Long, String> = emptyMap(),
    val writing: Boolean = false,
    val incomplete: Boolean = false,
    val audioError: String? = null,
    val spoken: List<String> = emptyList(),
    val markedRead: Map<ReadGroup, Set<Long>> = emptyMap()
) {
    val visible get() = edition?.picks.orEmpty().filter {
        responses[it.lead.id] !in listOf(Response.KNOWN, Response.LESS)
    }

    fun articles(group: ReadGroup): List<BriefArticle> {
        val current = edition ?: return emptyList()
        if (group == ReadGroup.PROMOTIONS) return current.promotions
        val saved = current.saved.mapTo(hashSetOf()) { it.key }
        return current.picks.flatMap { it.sources }.filterNot { it.key in saved }.distinctBy { it.id }
    }

    fun withSaved(article: BriefArticle, keep: Boolean): BriefState {
        val current = edition ?: return this
        val others = current.saved.filterNot { it.key == article.key }
        return copy(edition = current.copy(saved = if (keep) listOf(article) + others else others))
    }

    fun summary(pick: Pick): String {
        summaries[pick.lead.id]?.let { return it }
        return pick.sources.distinctBy { it.key.feed }.take(2).mapIndexedNotNull { index, article ->
            if (index == 0) article.preview.takeIf { it.isNotBlank() }?.excerpt()
            else if (article.title != pick.lead.title) "${article.source} · ${article.title}" else null
        }.joinToString("\n")
    }
}

internal class BriefingViewModel(
    private val feedId: Long,
    private val briefing: BriefingUseCase
) : ViewModel() {
    private val mutable = MutableStateFlow(BriefState())
    val state = mutable.asStateFlow()
    val playback = briefing.playback.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Playback())
    private var work: Job? = null
    private var marking: Job? = null
    private val openedIds = mutableSetOf<Long>()

    init {
        reload()
    }

    fun reload() {
        if (marking?.isActive == true) return
        work?.cancel()
        mutable.value = BriefState()
        work = viewModelScope.launch {
            runCatchingCancellable { briefing.edition(feedId.takeUnless { it == -1L }) }
                .onSuccess { mutable.value = BriefState(edition = it) }
                .onFailure { mutable.value = BriefState(failed = true) }
        }
    }

    fun write() {
        if (state.value.writing) return
        work = viewModelScope.launch {
            mutable.update { it.copy(writing = true, incomplete = false) }
            for (pick in state.value.visible) {
                val id = pick.lead.id
                if (id in state.value.summaries) continue
                val text = runCatchingCancellable { briefing.summarize(pick) }.getOrNull()
                if (text == null) {
                    mutable.update { it.copy(incomplete = true) }
                    break
                }
                mutable.update { it.copy(summaries = it.summaries + (id to text)) }
            }
            mutable.update { it.copy(writing = false) }
        }
    }

    fun respond(pick: Pick, choice: Response) {
        briefing.respond(pick, choice)
        mutable.update { it.copy(responses = it.responses + (pick.lead.id to choice)) }
    }

    fun save(article: BriefArticle) {
        val edition = state.value.edition ?: return
        val keep = edition.saved.none { it.key == article.key }
        viewModelScope.launch {
            runCatchingCancellable { briefing.save(article, keep) }.onSuccess {
                mutable.update { it.withSaved(article, keep) }
            }
        }
    }

    fun markRead(group: ReadGroup) {
        if (marking?.isActive == true || group in state.value.markedRead) return
        marking = viewModelScope.launch {
            runCatchingCancellable { briefing.markRead(state.value.articles(group)) }.onSuccess { ids ->
                mutable.update { it.copy(markedRead = it.markedRead + (group to ids)) }
            }
        }
    }

    fun restoreUnread(group: ReadGroup) {
        if (marking?.isActive == true) return
        val ids = state.value.markedRead[group] ?: return
        marking = viewModelScope.launch {
            runCatchingCancellable { briefing.restoreUnread(ids - openedIds) }.onSuccess {
                mutable.update { it.copy(markedRead = it.markedRead - group) }
            }
        }
    }

    fun play(title: String) {
        val snapshot = state.value
        val picks = snapshot.visible
        val error = briefing.play(title, picks, snapshot.summaries)
        mutable.update { it.copy(audioError = error, spoken = picks.map { pick -> pick.lead.title }) }
    }

    fun finish() = briefing.finish(state.value.visible)
    fun opened(id: Long) {
        openedIds += id
        briefing.opened(id)
    }

    fun pause() = briefing.togglePause()
    fun stop() = briefing.stop()
    fun nextStory() = briefing.nextStory()
    fun previousStory() = briefing.previousStory()
}
