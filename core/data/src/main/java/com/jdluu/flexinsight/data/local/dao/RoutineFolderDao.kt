package com.jdluu.flexinsight.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.jdluu.flexinsight.data.local.entity.RoutineFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RoutineFolderDao {
    @Query("SELECT * FROM routine_folders ORDER BY `index` ASC")
    fun observeAll(): Flow<List<RoutineFolderEntity>>

    @Query("SELECT * FROM routine_folders ORDER BY `index` ASC")
    suspend fun getAll(): List<RoutineFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(folders: List<RoutineFolderEntity>)

    @Query("DELETE FROM routine_folders")
    suspend fun deleteAll()
}
