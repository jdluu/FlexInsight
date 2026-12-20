package com.jdluu.flexinsight.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.jdluu.flexinsight.data.local.dao.ExerciseDao
import com.jdluu.flexinsight.data.local.dao.RoutineFolderDao
import com.jdluu.flexinsight.data.local.dao.SavedPlanDao
import com.jdluu.flexinsight.data.local.dao.SetDao
import com.jdluu.flexinsight.data.local.dao.WorkoutDao
import com.jdluu.flexinsight.data.local.entity.ExerciseEntity
import com.jdluu.flexinsight.data.local.entity.RoutineFolderEntity
import com.jdluu.flexinsight.data.local.entity.SavedPlanEntity
import com.jdluu.flexinsight.data.local.entity.SetEntity
import com.jdluu.flexinsight.data.local.entity.WorkoutEntity

@Database(
    entities = [
        WorkoutEntity::class,
        ExerciseEntity::class,
        SetEntity::class,
        RoutineFolderEntity::class,
        SavedPlanEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class FlexDatabase : RoomDatabase() {
    abstract fun workoutDao(): WorkoutDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun setDao(): SetDao
    abstract fun routineFolderDao(): RoutineFolderDao
    abstract fun savedPlanDao(): SavedPlanDao

    companion object {
        const val DATABASE_NAME = "flex_database"
    }
}
