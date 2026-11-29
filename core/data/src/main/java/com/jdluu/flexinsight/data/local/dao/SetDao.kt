package com.jdluu.flexinsight.data.local.dao

import androidx.room.*
import com.jdluu.flexinsight.data.local.entity.SetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SetDao {
    @Query("SELECT * FROM sets WHERE exerciseId = :exerciseId ORDER BY number")
    fun getSetsByExerciseIdFlow(exerciseId: String): Flow<List<SetEntity>>

    @Query("SELECT * FROM sets WHERE exerciseId = :exerciseId ORDER BY number")
    suspend fun getSetsByExerciseId(exerciseId: String): List<SetEntity>

    @Query("SELECT * FROM sets WHERE exerciseId IN (:exerciseIds) ORDER BY number")
    suspend fun getSetsByExerciseIds(exerciseIds: List<String>): List<SetEntity>

    /** Record sets from live workouts, newest workout first. */
    @Query(
        """
        SELECT s.* FROM sets s
        JOIN exercises e ON s.exerciseId = e.id
        JOIN workouts w ON e.workoutId = w.id
        WHERE s.isPersonalRecord = 1 AND w.isDeleted = 0
        ORDER BY w.startTime DESC, s.number
        LIMIT :limit
        """
    )
    fun getRecentPRsFlow(limit: Int): Flow<List<SetEntity>>

    /** Every set of every live workout, with what personal-record detection needs. */
    @Query(
        """
        SELECT s.id AS setId, COALESCE(e.exerciseTemplateId, e.name) AS exerciseKey,
            w.id AS workoutId, w.startTime AS workoutStartMillis, s.number AS setNumber,
            s.weight AS weightKg, s.reps AS reps
        FROM sets s
        JOIN exercises e ON s.exerciseId = e.id
        JOIN workouts w ON e.workoutId = w.id
        WHERE w.isDeleted = 0
        """
    )
    suspend fun getLoggedSets(): List<LoggedSetRow>

    @Query("UPDATE sets SET isPersonalRecord = 0 WHERE isPersonalRecord = 1")
    suspend fun clearPersonalRecords()

    /** Call with at most 900 ids: SQLite caps bound parameters per statement. */
    @Query("UPDATE sets SET isPersonalRecord = 1 WHERE id IN (:setIds)")
    suspend fun markPersonalRecords(setIds: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSet(set: SetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSets(sets: List<SetEntity>)

    @Update
    suspend fun updateSet(set: SetEntity)

    @Delete
    suspend fun deleteSet(set: SetEntity)

    @Query("DELETE FROM sets WHERE exerciseId = :exerciseId")
    suspend fun deleteSetsByExerciseId(exerciseId: String)
}

/** A row of [SetDao.getLoggedSets]. */
data class LoggedSetRow(
    val setId: String,
    val exerciseKey: String,
    val workoutId: String,
    val workoutStartMillis: Long,
    val setNumber: Int,
    val weightKg: Double?,
    val reps: Int?
)
