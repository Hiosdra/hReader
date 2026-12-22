package com.hiosdra.hreader.adapter.persistence

import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingHistoryDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleHistorySourceDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleMutationDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleStoryDao
import com.hiosdra.hreader.adapter.persistence.room.dao.SavedArticleDao
import com.hiosdra.hreader.adapter.persistence.room.entity.BriefRow
import com.hiosdra.hreader.adapter.persistence.room.entity.SavedArticle
import com.hiosdra.hreader.adapter.preferences.PreferenceStorage
import com.hiosdra.hreader.core.application.briefing.BriefArticle
import com.hiosdra.hreader.core.application.briefing.ItemKey
import com.hiosdra.hreader.core.application.briefing.Response
import com.hiosdra.hreader.core.application.briefing.Signal
import com.hiosdra.hreader.core.application.briefing.isPromotion
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.port.out.BriefingSource
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import java.security.MessageDigest
import java.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val CANDIDATE_LIMIT = 500
private const val STATUS_CHUNK = 400

private val responses = mapOf(
    ArticleInteraction.BRIEF_MORE.name to Response.MORE,
    ArticleInteraction.BRIEF_LESS.name to Response.LESS,
    ArticleInteraction.BRIEF_KNOWN.name to Response.KNOWN,
    ArticleInteraction.BRIEF_RESET.name to Response.RESET
)

private val dismissals = listOf(ArticleInteraction.BRIEF_LESS.name, ArticleInteraction.BRIEF_KNOWN.name)

internal class BriefingRepository(
    private val articles: ArticleHistorySourceDao,
    private val history: ReadingHistoryDao,
    private val embedder: TextEmbedder,
    private val preferences: PreferenceStorage,
    private val savedArticles: SavedArticleDao,
    private val mutations: ArticleMutationDao,
    private val stories: ArticleStoryDao
) : BriefingSource {
    private val bookmarks = stringSetPreferencesKey("brief_saved")
    private val savedMutex = Mutex()

    override suspend fun candidates(
        since: Instant,
        feedId: Long?,
        excluded: Set<ItemKey>,
        setAside: (BriefArticle) -> Boolean
    ): List<BriefArticle> {
        val result = ArrayList<BriefArticle>(CANDIDATE_LIMIT)
        val aside = ArrayList<BriefArticle>()
        var before: Instant? = null
        var beforeId: String? = null
        while (result.size < CANDIDATE_LIMIT) {
            val page = articles.briefCandidates(
                since, feedId, embedder.modelId, before = before, beforeId = beforeId, pageSize = CANDIDATE_LIMIT
            )
            for (row in page) {
                if (row.title.isBlank() || row.key() in excluded) continue
                val article = row.article() ?: continue
                if (setAside(article)) {
                    if (aside.size < CANDIDATE_LIMIT) aside.add(article)
                    continue
                }
                result.add(article)
                if (result.size == CANDIDATE_LIMIT) return result + aside
            }
            if (page.size < CANDIDATE_LIMIT) break
            before = page.last().publishedAt
            beforeId = page.last().id
        }
        return result + aside
    }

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
                cached[key]?.vector, cached[key]?.storyId,
                isPromotion(it.title.orEmpty(), cached[key]?.preview.orEmpty())
            )
        }.filter { it.response != Response.RESET }
        val implicit = reads.mapNotNull {
            val key = ItemKey(it.feedUrl ?: return@mapNotNull null, it.articleUrl ?: return@mapNotNull null)
            Signal(
                key, it.title.orEmpty(), Instant.ofEpochMilli(it.endedAt),
                vector = cached[key]?.vector, storyId = cached[key]?.storyId,
                promotion = isPromotion(it.title.orEmpty(), cached[key]?.preview.orEmpty())
            )
        }
        return (explicit + implicit).distinctBy { it.key }
    }

    override suspend fun dismissed(since: Instant): Set<ItemKey> =
        history.latestChoiceIdentities(responses.keys.toList(), dismissals, since.toEpochMilli())
            .mapTo(hashSetOf()) { ItemKey(it.feedUrl, it.articleUrl.trim()) }

    override suspend fun reviewed(since: Instant): Set<ItemKey> =
        history.interactionIdentities(ArticleInteraction.BRIEF_REVIEWED.name, since.toEpochMilli())
            .mapTo(hashSetOf()) { ItemKey(it.feedUrl, it.articleUrl.trim()) }

    override suspend fun saved(): List<BriefArticle> {
        val ids = savedMutex.withLock {
            importBookmarks()
            savedArticles.ids()
        }
        return byIds(ids.mapNotNull { it.toLongOrNull() }).sortedByDescending { it.published }
    }

    override suspend fun save(article: BriefArticle, keep: Boolean) = withContext(NonCancellable) {
        savedMutex.withLock {
            importBookmarks()
            if (keep) savedArticles.insertAll(listOf(SavedArticle(article.id.toString(), Instant.now())))
            else savedArticles.delete(article.id.toString())
        }
    }

    override suspend fun markRead(ids: Set<Long>): Set<Long> = withContext(NonCancellable) {
        val readAt = Instant.now()
        val siblings = ids.chunked(STATUS_CHUNK).flatMap { stories.getUnreadStorySiblings(it) }
        (ids.map(Long::toString) + siblings).distinct().chunked(STATUS_CHUNK).flatMapTo(mutableSetOf()) { chunk ->
            val unread = articles.unreadAmong(chunk)
            mutations.updateStatusForIds(unread, ArticleStatus.READ, readAt)
            unread.map(String::toLong)
        }
    }

    override suspend fun restoreUnread(ids: Set<Long>) = withContext(NonCancellable) {
        ids.map(Long::toString).chunked(STATUS_CHUNK).forEach {
            mutations.updateStatusForIds(it, ArticleStatus.UNREAD, null)
        }
    }

    private suspend fun importBookmarks() {
        preferences.awaitReady()
        val keys = preferences.get(bookmarks) ?: return
        val articles = byIds(keys.mapNotNull { it.substringBefore(':').toLongOrNull() })
            .filter { it.bookmark() in keys }
        savedArticles.insertAll(articles.map { SavedArticle(it.id.toString(), Instant.now()) })
        preferences.update { remove(bookmarks) }
    }

    private fun BriefArticle.bookmark(): String {
        val bytes = (key.feed + "\n" + key.url).toByteArray()
        return "$id:" + MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
    }

    private suspend fun byIds(ids: List<Long>) = ids.chunked(500).flatMap { batch ->
        articles.briefByIds(batch.map(Long::toString), embedder.modelId).mapNotNull { it.article() }
    }

    private fun BriefRow.key() = ItemKey(feedUrl, url.trim())

    private fun BriefRow.article(): BriefArticle? {
        val entry = id.toLongOrNull() ?: return null
        return BriefArticle(
            entry, key(), feedTitle, title, publishedAt,
            preview.orEmpty(), storyId, vector?.toFloats(), readingTime, leadImageUrl
        )
    }
}
