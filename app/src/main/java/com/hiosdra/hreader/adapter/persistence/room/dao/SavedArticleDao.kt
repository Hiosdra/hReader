package com.hiosdra.hreader.adapter.persistence.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.hiosdra.hreader.adapter.persistence.room.entity.SavedArticle

@Dao
interface SavedArticleDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(articles: List<SavedArticle>)

    @Query("SELECT articleId FROM saved_articles")
    suspend fun ids(): List<String>

    @Query("DELETE FROM saved_articles WHERE articleId = :articleId")
    suspend fun delete(articleId: String)

    @Query("DELETE FROM saved_articles")
    suspend fun clearAll()
}
