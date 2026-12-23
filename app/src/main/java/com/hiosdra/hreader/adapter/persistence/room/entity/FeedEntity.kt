package com.hiosdra.hreader.adapter.persistence.room.entity

import com.hiosdra.hreader.core.domain.model.FeedContentMode
import java.time.Instant
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "feeds")
data class FeedEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val siteUrl: String?,
    val feedUrl: String,
    val preloadAiOverview: Boolean = false,
    val autoMarkRead: Boolean = true,
    val preloadAiArticleSummary: Boolean = false,
    val contentMode: FeedContentMode? = null,
    val crawlerChangedAt: Instant? = null
)
