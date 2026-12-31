package com.hiosdra.hreader.core.application.observability

enum class SyncPerformanceOperation(val key: String) {
    ARTICLE_PAGES("article_pages"),
    OFFLINE_BACKLOG_TOP_UP("offline_backlog_top_up"),
    FULL_PAGE_PREFETCH("full_page_prefetch"),
    ARTICLE_REFRESH("article_refresh"),
    ORPHANED_CONTENT_CLEANUP("orphaned_content_cleanup"),
    ARTICLE_CONTENT_PREFETCH("article_content_prefetch"),
    ARTICLE_IMAGES_DOWNLOAD("article_images_download"),
    ENCLOSURE_IMAGES_DOWNLOAD("enclosure_images_download"),
    BATCH_PROCESSING("batch_processing"),
    ARTICLE_RECONCILIATION("article_reconciliation"),
    INCREMENTAL_SYNC("incremental_sync"),
    FULL_SYNC("full_sync")
}

data class SyncPerformanceRecord(
    val operationName: String,
    val timestamp: Long,
    val durationMs: Long,
    val batchSize: Int? = null,
    val totalArticles: Int? = null,
    val unchangedArticles: Int? = null,
    val insertedArticles: Int? = null,
    val updatedArticles: Int? = null,
    val isIncremental: Boolean? = null,
    val lastSyncHoursAgo: Long? = null,
    val syncMode: String? = null,
    val requestCount: Int? = null,
    val errorCount: Int? = null,
    val totalBytes: Long? = null,
    val throughputBytesPerSecond: Long? = null,
    val averageResponseMs: Long? = null,
    val maxConcurrentRequests: Int? = null
)

data class ArticleSyncStats(
    val fetched: Int = 0,
    val unchanged: Int = 0,
    val inserted: Int = 0,
    val updated: Int = 0
) {
    operator fun plus(other: ArticleSyncStats): ArticleSyncStats = ArticleSyncStats(
        fetched = fetched + other.fetched,
        unchanged = unchanged + other.unchanged,
        inserted = inserted + other.inserted,
        updated = updated + other.updated
    )
}
