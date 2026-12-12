package com.hiosdra.hreader.adapter.persistence.room.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "article_triage")
data class ArticleTriageEntity(
    @PrimaryKey val entryId: Long,
    val label: String,
    val noiseReason: String?,
    val interestScore: Float?,
    val classifiedAt: Instant,
    val keptByUser: Boolean
)
