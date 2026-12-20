package com.jdluu.flexinsight.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FlexDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FlexDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun migrate1To2_addsIsDeletedColumn() {
        helper.createDatabase("$TEST_DB-1-2", 1).close()

        val db = helper.runMigrationsAndValidate(
            "$TEST_DB-1-2",
            2,
            true,
            MIGRATION_1_2
        )

        db.query("PRAGMA table_info(workouts)").use { cursor ->
            var hasIsDeleted = false
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0 && cursor.getString(nameIndex) == "isDeleted") {
                    hasIsDeleted = true
                    break
                }
            }
            assertTrue("Expected isDeleted column on workouts after migration", hasIsDeleted)
        }
        db.close()
    }

    @Test
    fun migrate2To3_createsRoutineFoldersAndSavedPlans() {
        helper.createDatabase("$TEST_DB-2-3", 2).apply {
            execSQL(
                """
                INSERT INTO workouts (id, name, startTime, endTime, notes, routineId, lastSynced, needsSync, isDeleted)
                VALUES ('w1', 'Push', 1000, 2000, NULL, NULL, 1000, 0, 0)
                """.trimIndent()
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            "$TEST_DB-2-3",
            3,
            true,
            MIGRATION_2_3
        )

        db.execSQL(
            """
            INSERT INTO routine_folders (id, `index`, title, updatedAt, createdAt)
            VALUES (1, 0, 'Strength', '2026-01-02T00:00:00Z', '2026-01-01T00:00:00Z')
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO saved_plans (title, exercisesJson, createdAt, pushedToHevy, hevyRoutineId)
            VALUES ('Upper A', '[]', 1700000000000, 0, NULL)
            """.trimIndent()
        )

        db.query("SELECT title FROM routine_folders WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Strength", cursor.getString(0))
        }
        db.query("SELECT title, pushedToHevy FROM saved_plans").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Upper A", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
        }
        db.query("SELECT name FROM workouts WHERE id = 'w1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Push", cursor.getString(0))
        }
        db.close()
    }

    @Test
    fun migrate1To3_migratesAcrossAllVersions() {
        helper.createDatabase("$TEST_DB-1-3", 1).apply {
            execSQL(
                """
                INSERT INTO workouts (id, name, startTime, endTime, notes, routineId, lastSynced, needsSync)
                VALUES ('w1', 'Pull', 1000, 2000, NULL, NULL, 1000, 0)
                """.trimIndent()
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            "$TEST_DB-1-3",
            3,
            true,
            MIGRATION_1_2,
            MIGRATION_2_3
        )

        db.query("SELECT isDeleted FROM workouts WHERE id = 'w1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM routine_folders").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM saved_plans").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        db.close()
    }

    companion object {
        private const val TEST_DB = "flex-migration-test"
    }
}
