package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PaperDao {
    @Query("SELECT * FROM research_papers ORDER BY updatedAt DESC")
    fun observeAllPapers(): Flow<List<PaperEntity>>

    @Query("SELECT * FROM research_papers WHERE id = :id LIMIT 1")
    fun observePaperById(id: Long): Flow<PaperEntity?>

    @Query("SELECT * FROM research_papers WHERE id = :id LIMIT 1")
    suspend fun getPaperById(id: Long): PaperEntity?

    @Query("SELECT * FROM research_papers ORDER BY updatedAt DESC")
    suspend fun getAllPapersSnapshot(): List<PaperEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPaper(entity: PaperEntity): Long

    @Update
    suspend fun updatePaper(entity: PaperEntity)

    @Query("DELETE FROM research_papers WHERE id = :id")
    suspend fun deletePaperById(id: Long)
}
