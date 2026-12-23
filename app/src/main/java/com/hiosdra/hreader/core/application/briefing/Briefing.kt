package com.hiosdra.hreader.core.application.briefing

import com.hiosdra.hreader.core.application.story.cosineSimilarity
import java.time.Duration
import java.time.Instant

internal data class ItemKey(val feed: String, val url: String)

internal data class BriefArticle(
    val id: Long,
    val key: ItemKey,
    val source: String,
    val title: String,
    val published: Instant,
    val preview: String = "",
    val storyId: Long? = null,
    val vector: FloatArray? = null,
    val minutes: Int? = null,
    val imageUrl: String? = null
) {
    val words = keywords(title)
}

internal enum class Response { MORE, LESS, KNOWN, RESET }

internal data class Signal(
    val key: ItemKey,
    val title: String,
    val at: Instant,
    val response: Response? = null,
    val vector: FloatArray? = null,
    val storyId: Long? = null,
    val promotion: Boolean = isPromotion(title)
) {
    val words = keywords(title)
}

internal enum class Reason { UPDATE, INTEREST, COVERAGE, FAMILIAR, FRESH, DISCOVERY }

internal data class Pick(
    val lead: BriefArticle,
    val sources: List<BriefArticle>,
    val reason: Reason,
    val previous: String? = null
)

private const val REPEATED_TITLE = 0.78
private const val RELATED_TITLE = 0.52
private const val DISCOVERY_RELUCTANCE = 0.05
private val word = Regex("""[\p{L}\p{N}]+(?:\.\d+)*""")
private val common = setOf("the", "and", "for", "from", "this", "with", "jak", "czy", "się", "dla", "jest", "nie")

internal fun keywords(title: String) = word.findAll(title.lowercase())
    .map { it.value }.filter { (it.length > 2 || it.any(Char::isDigit)) && it !in common }.toSet()

private fun overlap(a: Set<String>, b: Set<String>): Double {
    if (a.isEmpty() || b.isEmpty()) return 0.0
    return 2.0 * a.count { it in b } / (a.size + b.size)
}

private fun BriefArticle.matches(other: BriefArticle): Boolean {
    if (key.url.isNotBlank() && key.url == other.key.url) return true
    if (Duration.between(published, other.published).abs() > Duration.ofHours(48)) return false
    return (storyId != null && storyId == other.storyId) ||
        repeatsTitle(title, words, other.title, other.words)
}

private fun repeatsTitle(title: String, words: Set<String>, other: String, otherWords: Set<String>) =
    sameTitle(title, words, other, otherWords, REPEATED_TITLE) &&
        (words.withoutFormsOf(otherWords).isEmpty() || otherWords.withoutFormsOf(words).isEmpty())

private fun Set<String>.withoutFormsOf(others: Set<String>) = filterNot { word ->
    others.any { it == word || (word.none(Char::isDigit) && it.commonPrefixWith(word).length >= maxOf(4, maxOf(it.length, word.length) - 3)) }
}

private fun sameTitle(title: String, words: Set<String>, other: String, otherWords: Set<String>, threshold: Double) =
    title.equals(other, ignoreCase = true) ||
        (words.size >= 4 && otherWords.size >= 4 && overlap(words, otherWords) >= threshold)

internal fun BriefArticle.similarity(otherWords: Set<String>, otherVector: FloatArray?): Double {
    val lexical = overlap(words, otherWords)
    val semantic = if (vector != null && otherVector != null) {
        ((cosineSimilarity(vector, otherVector) - 0.45) / 0.55).coerceIn(0.0, 1.0)
    } else 0.0
    return maxOf(lexical, semantic)
}

private data class Candidate(val pick: Pick, val score: Double, val interest: Double, val reluctance: Double)

private fun rank(article: BriefArticle, signals: List<Signal>, habits: Habits, now: Instant): Candidate {
    var positive = 0.0
    var negative = 0.0
    var affinity = 0.0
    var previous: Signal? = null
    var closest = 0.0
    for (signal in signals) {
        val similarity = article.similarity(signal.words, signal.vector)
        val days = Duration.between(signal.at, now).toDays().coerceAtLeast(0)
        val weight = recency(signal.at, now)
        when (signal.response) {
            Response.LESS -> negative = maxOf(negative, weight * similarity)
            Response.MORE -> positive = maxOf(positive, weight * similarity * 1.6)
            Response.KNOWN, null -> {
                if (signal.response == null) {
                    positive = maxOf(positive, weight * similarity)
                    if (signal.key.feed == article.key.feed) affinity += weight
                }
                val linked = article.storyId != null && article.storyId == signal.storyId
                val lexical = overlap(article.words, signal.words)
                val related = if (linked) maxOf(0.65, lexical) else lexical
                val sameStory = linked || sameTitle(article.title, article.words, signal.title, signal.words, RELATED_TITLE)
                val followsUp = article.published > signal.at
                val repeats = linked || repeatsTitle(article.title, article.words, signal.title, signal.words)
                if (days <= 14 && related > closest && sameStory && (followsUp || repeats)) {
                    previous = signal
                    closest = related
                }
            }
            Response.RESET -> Unit
        }
    }
    val update = previous?.takeIf { old ->
        article.published > old.at && article.words.any { it !in old.words }
    }
    val novelty = when {
        update != null -> 0.36
        previous != null && article.words == previous.words -> -2.0
        previous != null -> -1.1
        else -> 0.0
    }
    val interest = positive - 2 * negative
    val hours = Duration.between(article.published, now).toHours().coerceAtLeast(0)
    val score = 0.60 / (1 + hours / 24.0) + interest + novelty +
        0.055 * affinity.coerceAtMost(4.0) + 0.12 * article.preview.length.coerceAtMost(200) / 200
    val reason = when {
        update != null -> Reason.UPDATE
        interest >= 0.25 -> Reason.INTEREST
        affinity >= 1 -> Reason.FAMILIAR
        else -> Reason.FRESH
    }
    val reluctance = habits.reluctance(article)
    return Candidate(Pick(article, listOf(article), reason, update?.title), score - reluctance, interest, reluctance)
}

internal fun List<Signal>.hiddenKeys() = filter { it.response == Response.KNOWN || it.response == Response.LESS }
    .mapTo(hashSetOf()) { it.key }

internal fun selectBriefing(
    articles: List<BriefArticle>,
    signals: List<Signal>,
    now: Instant,
    habits: Habits = Habits(emptyList(), now)
): List<Pick> {
    val hidden = signals.hiddenKeys()
    val groups = mutableListOf<MutableList<Candidate>>()
    articles.asSequence().filter { it.key !in hidden && it.title.isNotBlank() }
        .map { rank(it, signals, habits, now) }
        .sortedByDescending { it.score }
        .forEach { candidate ->
            val group = groups.firstOrNull { it.first().pick.lead.matches(candidate.pick.lead) }
            if (group == null) groups.add(mutableListOf(candidate)) else group.add(candidate)
        }
    val pool = groups.map { members ->
        val best = members.first()
        val sources = members.map { it.pick.lead }
        val count = sources.distinctBy { it.key.feed }.size
        val reason = if (count > 1 && best.pick.reason == Reason.FRESH) Reason.COVERAGE else best.pick.reason
        best.copy(
            pick = best.pick.copy(sources = sources, reason = reason),
            score = best.score + 0.09 * (count - 1).coerceAtMost(4)
        )
    }.filter { it.score + it.reluctance > 0 }.toMutableList()
    val picks = mutableListOf<Pick>()
    while (pool.isNotEmpty() && picks.size < 10) {
        fun adjusted(candidate: Candidate): Double {
            val lead = candidate.pick.lead
            val repeatedFeed = picks.count { it.lead.key.feed == lead.key.feed }
            val similarity = picks.maxOfOrNull { overlap(lead.words, it.lead.words) } ?: 0.0
            return candidate.score - 0.32 * repeatedFeed - 0.45 * similarity
        }
        val discovery = if (picks.size == 4 && signals.any { it.response == null || it.response == Response.MORE }) {
            pool.filter { candidate ->
                candidate.interest in 0.0..0.12 && candidate.pick.previous == null &&
                    candidate.reluctance < DISCOVERY_RELUCTANCE &&
                    signals.none { it.key.feed == candidate.pick.lead.key.feed }
            }.maxByOrNull(::adjusted)
        } else null
        val next = discovery ?: pool.maxBy(::adjusted)
        picks += if (discovery == null) next.pick else next.pick.copy(reason = Reason.DISCOVERY)
        pool.remove(next)
    }
    return picks
}
