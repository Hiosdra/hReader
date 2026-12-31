package com.hiosdra.hreader.adapter.persistence.room.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Query
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleListItem
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleReaderItem
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.Flow
import java.time.Instant

private const val RELATED_STORY_COUNT =
    "(SELECT COUNT(*) FROM article_story_links mine " +
        "INNER JOIN article_story_links other ON other.storyId = mine.storyId " +
        "AND other.entryId != mine.entryId " +
        "INNER JOIN articles sibling ON sibling.id = CAST(other.entryId AS TEXT) " +
        "WHERE mine.entryId = CAST(a.id AS INTEGER)) AS relatedStoryCount"

private const val LIST_COLUMNS =
    "a.id AS id, a.title AS title, a.author AS author, a.url AS url, " +
        "a.publishedAt AS publishedAt, a.preview AS preview, a.readingTime AS readingTime, " +
        "a.leadImageUrl AS leadImageUrl, a.status AS status, " +
        "a.backlogFetchedAt AS backlogFetchedAt, a.feedId AS feedId, " +
        "f.title AS feedTitle, f.siteUrl AS feedSiteUrl, f.feedUrl AS feedUrl, " +
        "f.autoMarkRead AS feedAutoMarkRead, " +
        RELATED_STORY_COUNT

private const val FROM_ARTICLES_WITH_FEED = "FROM articles a LEFT JOIN feeds f ON f.id = a.feedId"
private const val FROM_ARTICLES = "FROM articles a"
private const val SESSION_VISIBILITY_FILTER =
    "(:includeRead = 1 OR (a.status IS NULL OR a.status != :readStatus) " +
        "OR (a.readAt IS NOT NULL AND a.readAt >= :sessionStart))"
private const val FEED_VISIBILITY_FILTER = "a.feedId = :feedId AND $SESSION_VISIBILITY_FILTER"
private const val LIST_ORDER = "ORDER BY a.publishedAt ASC, a.id ASC"
private const val MATCHES_FTS_ONLY =
    "a.rowid IN (SELECT rowid FROM articles_fts WHERE articles_fts MATCH :ftsQuery)"
private const val MATCHES_SEARCH =
    "a.rowid IN (SELECT rowid FROM articles_fts WHERE articles_fts MATCH :ftsQuery " +
        "UNION SELECT matchedArticles.rowid FROM articles matchedArticles " +
        "WHERE matchedArticles.feedId IN (SELECT matchedFeeds.id FROM feeds matchedFeeds " +
        "WHERE LOWER(matchedFeeds.title) LIKE :titleQuery))"
private const val WINDOW_SUMMARY_COLUMNS =
    "COUNT(*) AS totalCount, " +
        "COALESCE(SUM(CASE WHEN a.publishedAt < :publishedAt OR " +
        "(a.publishedAt = :publishedAt AND a.id < :articleId) THEN 1 ELSE 0 END), 0) AS beforeCount, " +
        "COALESCE(SUM(CASE WHEN a.id = :articleId THEN 1 ELSE 0 END), 0) AS visibleCount"
private const val BEFORE_CURSOR =
    "(a.publishedAt < :publishedAt OR (a.publishedAt = :publishedAt AND a.id < :articleId)) " +
        "ORDER BY a.publishedAt DESC, a.id DESC LIMIT :limit"
private const val AFTER_CURSOR =
    "(a.publishedAt > :publishedAt OR (a.publishedAt = :publishedAt AND a.id > :articleId)) " +
        "ORDER BY a.publishedAt ASC, a.id ASC LIMIT :limit"

data class ArticleCountsRow(
    val unreadCount: Int,
    val readCount: Int
)

data class ArticleWindowSummary(
    val totalCount: Int,
    val beforeCount: Int,
    val visibleCount: Int
)

@Dao
interface ArticleQueryDao {
    @Query("SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED WHERE $SESSION_VISIBILITY_FILTER $LIST_ORDER")
    fun pageAllArticles(
        includeRead: Boolean,
        sessionStart: Instant,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): PagingSource<Int, ArticleListItem>

    @Query(
        "SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED " +
            "WHERE $FEED_VISIBILITY_FILTER $LIST_ORDER"
    )
    fun pageFeedArticles(
        feedId: Long,
        includeRead: Boolean,
        sessionStart: Instant,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): PagingSource<Int, ArticleListItem>

    @Query(
        "SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED " +
            "WHERE $SESSION_VISIBILITY_FILTER AND $MATCHES_SEARCH $LIST_ORDER"
    )
    fun pageSearchResultsAcrossFeeds(
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): PagingSource<Int, ArticleListItem>

    @Query(
        "SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED " +
            "WHERE $FEED_VISIBILITY_FILTER AND $MATCHES_SEARCH $LIST_ORDER"
    )
    fun pageSearchResultsInFeed(
        feedId: Long,
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): PagingSource<Int, ArticleListItem>

    @Query(
        "SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED " +
            "WHERE $SESSION_VISIBILITY_FILTER $LIST_ORDER LIMIT :limit OFFSET :offset"
    )
    suspend fun loadAllArticlesPage(
        includeRead: Boolean,
        sessionStart: Instant,
        limit: Int,
        offset: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<ArticleListItem>

    @Query(
        "SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED " +
            "WHERE $FEED_VISIBILITY_FILTER $LIST_ORDER LIMIT :limit OFFSET :offset"
    )
    suspend fun loadFeedArticlesPage(
        feedId: Long,
        includeRead: Boolean,
        sessionStart: Instant,
        limit: Int,
        offset: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<ArticleListItem>

    @Query(
        "SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED " +
            "WHERE $SESSION_VISIBILITY_FILTER AND $MATCHES_FTS_ONLY $LIST_ORDER LIMIT :limit OFFSET :offset"
    )
    suspend fun loadFtsSearchResultsAcrossFeedsPage(
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        limit: Int,
        offset: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<ArticleListItem>

    @Query(
        "SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED " +
            "WHERE $SESSION_VISIBILITY_FILTER AND $MATCHES_SEARCH $LIST_ORDER LIMIT :limit OFFSET :offset"
    )
    suspend fun loadSearchResultsAcrossFeedsPage(
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        limit: Int,
        offset: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<ArticleListItem>

    @Query(
        "SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED " +
            "WHERE $FEED_VISIBILITY_FILTER AND $MATCHES_FTS_ONLY $LIST_ORDER LIMIT :limit OFFSET :offset"
    )
    suspend fun loadFtsSearchResultsInFeedPage(
        feedId: Long,
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        limit: Int,
        offset: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<ArticleListItem>

    @Query(
        "SELECT $LIST_COLUMNS $FROM_ARTICLES_WITH_FEED " +
            "WHERE $FEED_VISIBILITY_FILTER AND $MATCHES_SEARCH $LIST_ORDER LIMIT :limit OFFSET :offset"
    )
    suspend fun loadSearchResultsInFeedPage(
        feedId: Long,
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        limit: Int,
        offset: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<ArticleListItem>

    @Query("SELECT $WINDOW_SUMMARY_COLUMNS $FROM_ARTICLES WHERE $SESSION_VISIBILITY_FILTER")
    suspend fun summarizeAllArticlesWindow(
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): ArticleWindowSummary

    @Query("SELECT $WINDOW_SUMMARY_COLUMNS $FROM_ARTICLES WHERE $FEED_VISIBILITY_FILTER")
    suspend fun summarizeFeedArticlesWindow(
        feedId: Long,
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): ArticleWindowSummary

    @Query(
        "SELECT $WINDOW_SUMMARY_COLUMNS $FROM_ARTICLES " +
            "WHERE $SESSION_VISIBILITY_FILTER AND $MATCHES_SEARCH"
    )
    suspend fun summarizeSearchWindowAcrossFeeds(
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): ArticleWindowSummary

    @Query(
        "SELECT $WINDOW_SUMMARY_COLUMNS $FROM_ARTICLES " +
            "WHERE $FEED_VISIBILITY_FILTER AND $MATCHES_SEARCH"
    )
    suspend fun summarizeSearchWindowInFeed(
        feedId: Long,
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): ArticleWindowSummary

    @Query("SELECT publishedAt FROM articles WHERE id = :articleId")
    suspend fun getPublishedAt(articleId: String): Instant?

    @Query("SELECT a.id $FROM_ARTICLES WHERE $SESSION_VISIBILITY_FILTER AND $BEFORE_CURSOR")
    suspend fun getAllArticlesBefore(
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>

    @Query("SELECT a.id $FROM_ARTICLES WHERE $FEED_VISIBILITY_FILTER AND $BEFORE_CURSOR")
    suspend fun getFeedArticlesBefore(
        feedId: Long,
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>

    @Query(
        "SELECT a.id $FROM_ARTICLES WHERE $SESSION_VISIBILITY_FILTER AND $MATCHES_SEARCH AND $BEFORE_CURSOR"
    )
    suspend fun getSearchArticlesBeforeAcrossFeeds(
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>

    @Query(
        "SELECT a.id $FROM_ARTICLES WHERE $FEED_VISIBILITY_FILTER AND $MATCHES_SEARCH AND $BEFORE_CURSOR"
    )
    suspend fun getSearchArticlesBeforeInFeed(
        feedId: Long,
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>

    @Query("SELECT a.id $FROM_ARTICLES WHERE $SESSION_VISIBILITY_FILTER AND $AFTER_CURSOR")
    suspend fun getAllArticlesAfter(
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>

    @Query("SELECT a.id $FROM_ARTICLES WHERE $FEED_VISIBILITY_FILTER AND $AFTER_CURSOR")
    suspend fun getFeedArticlesAfter(
        feedId: Long,
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>

    @Query(
        "SELECT a.id $FROM_ARTICLES WHERE $SESSION_VISIBILITY_FILTER AND $MATCHES_SEARCH AND $AFTER_CURSOR"
    )
    suspend fun getSearchArticlesAfterAcrossFeeds(
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>

    @Query(
        "SELECT a.id $FROM_ARTICLES WHERE $FEED_VISIBILITY_FILTER AND $MATCHES_SEARCH AND $AFTER_CURSOR"
    )
    suspend fun getSearchArticlesAfterInFeed(
        feedId: Long,
        articleId: String,
        publishedAt: Instant,
        includeRead: Boolean,
        sessionStart: Instant,
        ftsQuery: String,
        titleQuery: String,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<String>

    @Query(
        "SELECT " +
            "COALESCE(SUM(CASE WHEN a.status IS NULL OR a.status != :readStatus THEN 1 ELSE 0 END), 0) " +
            "AS unreadCount, " +
            "COALESCE(SUM(CASE WHEN a.status = :readStatus THEN 1 ELSE 0 END), 0) AS readCount " +
            "FROM articles a"
    )
    fun observeCountsAcrossFeeds(
        readStatus: ArticleStatus = ArticleStatus.READ
    ): Flow<ArticleCountsRow>

    @Query(
        "SELECT " +
            "COALESCE(SUM(CASE WHEN a.status IS NULL OR a.status != :readStatus THEN 1 ELSE 0 END), 0) " +
            "AS unreadCount, " +
            "COALESCE(SUM(CASE WHEN a.status = :readStatus THEN 1 ELSE 0 END), 0) AS readCount " +
            "FROM articles a WHERE a.feedId = :feedId"
    )
    fun observeCountsInFeed(
        feedId: Long,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): Flow<ArticleCountsRow>

    @Query(
        "SELECT a.id AS id, a.title AS title, a.author AS author, a.url AS url, " +
            "a.publishedAt AS publishedAt, a.preview AS preview, a.readingTime AS readingTime, " +
            "a.enclosures AS enclosures, a.status AS status, " +
            "a.backlogFetchedAt AS backlogFetchedAt, a.feedId AS feedId, " +
            "f.title AS feedTitle, f.siteUrl AS feedSiteUrl, f.feedUrl AS feedUrl, " +
            "f.autoMarkRead AS feedAutoMarkRead, $RELATED_STORY_COUNT " +
            "$FROM_ARTICLES_WITH_FEED " +
            "WHERE a.id IN (:ids) ORDER BY a.publishedAt ASC, a.id ASC"
    )
    fun getArticlesWithFeedByIds(ids: List<String>): Flow<List<ArticleReaderItem>>
}
