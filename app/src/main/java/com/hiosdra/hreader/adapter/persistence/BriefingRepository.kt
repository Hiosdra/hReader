package com.hiosdra.hreader.adapter.persistence

import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingHistoryDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleHistorySourceDao
import com.hiosdra.hreader.adapter.persistence.room.entity.BriefRow
import com.hiosdra.hreader.adapter.preferences.PreferenceStorage
import com.hiosdra.hreader.core.application.briefing.BriefArticle
import com.hiosdra.hreader.core.application.briefing.ItemKey
import com.hiosdra.hreader.core.application.briefing.Response
import com.hiosdra.hreader.core.application.briefing.Signal
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.port.out.BriefingSource
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import java.security.MessageDigest
import java.time.Instant

private val responses = mapOf(
    ArticleInteraction.BRIEF_MORE.name to Response.MORE,
    ArticleInteraction.BRIEF_LESS.name to Response.LESS,
    ArticleInteraction.BRIEF_KNOWN.name to Response.KNOWN,
    ArticleInteraction.BRIEF_RESET.name to Response.RESET
)

internal class BriefingRepository(
    private val articles: ArticleHistorySourceDao,
    private val history: ReadingHistoryDao,
    private val embedder: TextEmbedder,
    private val preferences: PreferenceStorage
) : BriefingSource {
    private val bookmarks = stringSetPreferencesKey("brief_saved")

    override suspend fun candidates(since: Instant, feedId: Long?) =
        articles.briefCandidates(since, feedId, embedder.modelId).mapNotNull { it.article() }

    override suspend fun signals(since: Instant): List<Signal> {
        val reads = history.recentDeepReads(since.toEpochMilli()).distinctBy { it.articleKey }
        val choices = history.recentChoices(responses.keys.toList(), since.toEpochMilli())
            .distinctBy { it.articleKey }
        val cached = byIds((reads.map { it.entryId } + choices.map { it.entryId }).distinct())
            .associateBy { it.key }
        val explicit = choices.mapNotNull {
            val key = ItemKey(it.feedUrl ?: return@mapNotNull null, it.articleUrl ?: return@mapNotNull null)
            Signal(
                key, it.title.orEmpty(), Instant.ofEpochMilli(it.occurredAt), responses[it.type],
                cached[key]?.vector, cached[key]?.storyId
            )
        }.filter { it.response != Response.RESET }
        val implicit = reads.mapNotNull {
            val key = ItemKey(it.feedUrl ?: return@mapNotNull null, it.articleUrl ?: return@mapNotNull null)
            Signal(
                key, it.title.orEmpty(), Instant.ofEpochMilli(it.endedAt),
                vector = cached[key]?.vector, storyId = cached[key]?.storyId
            )
        }
        return (explicit + implicit).distinctBy { it.key }
    }

    override suspend fun reviewed(since: Instant): Set<ItemKey> =
        history.recentChoices(listOf(ArticleInteraction.BRIEF_REVIEWED.name), since.toEpochMilli(), 500)
            .mapNotNull { ItemKey(it.feedUrl ?: return@mapNotNull null, it.articleUrl ?: return@mapNotNull null) }
            .toSet()

    override suspend fun saved(): List<BriefArticle> {
        preferences.awaitReady()
        val keys = preferences.get(bookmarks).orEmpty()
        return byIds(keys.mapNotNull { it.substringBefore(':').toLongOrNull() })
            .filter { it.bookmark() in keys }.sortedByDescending { it.published }
    }

    override fun save(article: BriefArticle, keep: Boolean) {
        val key = article.bookmark()
        preferences.update {
            val previous = this[bookmarks].orEmpty()
            this[bookmarks] = if (keep) previous + key else previous - key
        }
    }

    private fun BriefArticle.bookmark(): String {
        val bytes = (key.feed + "\n" + key.url).toByteArray()
        return "$id:" + MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
    }

    private suspend fun byIds(ids: List<Long>) = ids.chunked(500).flatMap { batch ->
        articles.briefByIds(batch.map(Long::toString), embedder.modelId).mapNotNull { it.article() }
    }

    private fun BriefRow.article(): BriefArticle? {
        val entry = id.toLongOrNull() ?: return null
        return BriefArticle(
            entry, ItemKey(feedUrl, url.trim()), feedTitle, title, publishedAt,
            preview.orEmpty(), storyId, vector?.toFloats(), readingTime
        )
    }
}
