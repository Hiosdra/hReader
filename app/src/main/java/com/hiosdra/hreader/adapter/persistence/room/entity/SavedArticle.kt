package com.hiosdra.hreader.adapter.persistence.room.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "saved_articles")
data class SavedArticle(
    @PrimaryKey val articleId: String,
    val savedAt: Instant
)
