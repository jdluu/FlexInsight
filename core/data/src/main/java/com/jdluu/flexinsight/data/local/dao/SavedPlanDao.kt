package com.jdluu.flexinsight.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.jdluu.flexinsight.data.local.entity.SavedPlanEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedPlanDao {
    @Query("SELECT * FROM saved_plans ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SavedPlanEntity>>

    @Query("SELECT * FROM saved_plans WHERE id = :id")
    suspend fun getById(id: Long): SavedPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(plan: SavedPlanEntity): Long

    @Query("UPDATE saved_plans SET pushedToHevy = 1, hevyRoutineId = :hevyRoutineId WHERE id = :id")
    suspend fun markPushed(id: Long, hevyRoutineId: String?)

    @Query("DELETE FROM saved_plans WHERE id = :id")
    suspend fun deleteById(id: Long)
}
