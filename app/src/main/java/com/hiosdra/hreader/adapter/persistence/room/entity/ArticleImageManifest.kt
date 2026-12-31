package com.hiosdra.hreader.adapter.persistence.room.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

const val MAX_IMAGE_ATTEMPTS = 3

@Entity(
    tableName = "article_image_manifest",
    primaryKeys = ["entryId", "originalUrl"]
)
data class ArticleImageManifest(
    val entryId: Long,
    val originalUrl: String,
    @ColumnInfo(defaultValue = "0")
    val failedAttempts: Int = 0
)
