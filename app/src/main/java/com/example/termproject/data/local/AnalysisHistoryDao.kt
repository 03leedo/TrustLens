package com.example.termproject.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AnalysisHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AnalysisHistoryEntity): Long

    @Query("SELECT * FROM analysis_history ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<AnalysisHistoryEntity>>

    @Query("SELECT * FROM analysis_history ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<AnalysisHistoryEntity>>

    @Query("SELECT * FROM analysis_history WHERE id = :id")
    suspend fun findById(id: Long): AnalysisHistoryEntity?

    @Query("DELETE FROM analysis_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM analysis_history")
    suspend fun clearAll()
}
