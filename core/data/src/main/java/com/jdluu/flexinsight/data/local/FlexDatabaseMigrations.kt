package com.jdluu.flexinsight.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room migrations.
 * - Version 2 adds [Workout.isDeleted] for Hevy delete events.
 * - Version 3 adds `routine_folders` and `saved_plans` tables.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE workouts ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `routine_folders` (`id` INTEGER NOT NULL, `index` INTEGER NOT NULL, `title` TEXT NOT NULL, `updatedAt` TEXT NOT NULL, `createdAt` TEXT NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `saved_plans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `exercisesJson` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `pushedToHevy` INTEGER NOT NULL, `hevyRoutineId` TEXT)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_saved_plans_createdAt` ON `saved_plans` (`createdAt`)"
        )
    }
}
