package com.hiosdra.hreader.core.application.briefing

import java.time.Duration
import java.time.Instant

private const val MINIMUM_OPENED = 5
private const val RELATED_TOPIC = 0.35
private const val FEED_PENALTY = 0.35
private const val TOPIC_PENALTY = 0.30
internal const val TOPIC_SAMPLE = 400

internal data class Glance(
    val key: ItemKey,
    val title: String,
    val at: Instant,
    val opened: Boolean,
    val vector: FloatArray? = null,
    val storyId: Long? = null
) {
    val words = keywords(title)
}

private class Tally {
    var seen = 0.0
    var opened = 0.0

    fun add(weight: Double, wasOpened: Boolean) {
        seen += weight
        if (wasOpened) opened += weight
    }

    fun reluctance(usualRate: Double): Double =
        (1 - (opened + 1) / (usualRate * seen + 1)).coerceAtLeast(0.0)
}

internal class Habits(glances: List<Glance>, private val now: Instant) {
    private val considered = glances.perStory()
    private val overall = considered.tally()
    private val usualRate = if (overall.seen > 0) overall.opened / overall.seen else 0.0
    private val feeds = considered.groupBy { it.key.feed }.mapValues { it.value.tally() }
    private val recent = considered.sortedByDescending { it.at }.take(TOPIC_SAMPLE)
    private val established = considered.count { it.opened } >= MINIMUM_OPENED

    fun reluctance(article: BriefArticle): Double {
        if (!established) return 0.0
        val feed = feeds[article.key.feed]?.reluctance(usualRate) ?: 0.0
        return FEED_PENALTY * feed + TOPIC_PENALTY * topic(article).reluctance(usualRate)
    }

    private fun topic(article: BriefArticle) = Tally().apply {
        recent.forEach { glance ->
            val similarity = article.similarity(glance.words, glance.vector)
            if (similarity >= RELATED_TOPIC) add(similarity * recency(glance.at, now), glance.opened)
        }
    }

    private fun List<Glance>.tally() = Tally().also { tally ->
        forEach { tally.add(recency(it.at, now), it.opened) }
    }
}

private fun List<Glance>.perStory(): List<Glance> {
    val openedStories = filter { it.opened }.mapNotNullTo(hashSetOf()) { it.storyId }
    return filter { it.opened || it.storyId == null || it.storyId !in openedStories }
}

internal fun recency(at: Instant, now: Instant): Double =
    1.0 / (1 + Duration.between(at, now).toDays().coerceAtLeast(0) / 30.0)
