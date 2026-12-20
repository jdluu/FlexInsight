package com.jdluu.flexinsight.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.jdluu.flexinsight.TestApplication
import com.jdluu.flexinsight.data.local.entity.RoutineFolderEntity
import com.jdluu.flexinsight.data.local.entity.SavedPlanEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class FlexDatabaseV3Test {

    private lateinit var context: Context
    private lateinit var database: FlexDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FlexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun routineFolderDao_ordersByIndexUpsertsAndDeletesAll() = runTest {
        val dao = database.routineFolderDao()
        val folders = listOf(
            RoutineFolderEntity(
                id = 20,
                index = 2,
                title = "Accessory",
                updatedAt = "2026-01-03T00:00:00Z",
                createdAt = "2026-01-01T00:00:00Z"
            ),
            RoutineFolderEntity(
                id = 10,
                index = 0,
                title = "Push",
                updatedAt = "2026-01-02T00:00:00Z",
                createdAt = "2026-01-01T00:00:00Z"
            ),
            RoutineFolderEntity(
                id = 15,
                index = 1,
                title = "Pull",
                updatedAt = "2026-01-02T00:00:00Z",
                createdAt = "2026-01-01T00:00:00Z"
            )
        )

        dao.upsertAll(folders)

        assertEquals(listOf(10, 15, 20), dao.getAll().map { it.id })
        assertEquals(listOf("Push", "Pull", "Accessory"), dao.observeAll().first().map { it.title })

        dao.upsertAll(
            listOf(
                RoutineFolderEntity(
                    id = 10,
                    index = 5,
                    title = "Push Updated",
                    updatedAt = "2026-01-04T00:00:00Z",
                    createdAt = "2026-01-01T00:00:00Z"
                )
            )
        )
        val afterUpsert = dao.getAll()
        assertEquals(listOf(15, 20, 10), afterUpsert.map { it.id })
        assertEquals("Push Updated", afterUpsert.last().title)

        dao.deleteAll()
        assertTrue(dao.getAll().isEmpty())
        assertTrue(dao.observeAll().first().isEmpty())
    }

    @Test
    fun savedPlanDao_observesNewestFirstMarksPushedAndDeletes() = runTest {
        val dao = database.savedPlanDao()
        val olderId = dao.upsert(
            SavedPlanEntity(
                title = "Older Upper",
                exercisesJson = """[{"name":"Bench Press","sets":3,"reps":8}]""",
                createdAt = 1_000L
            )
        )
        val newerId = dao.upsert(
            SavedPlanEntity(
                title = "Newer Lower",
                exercisesJson = """[{"name":"Squat","sets":4,"reps":6}]""",
                createdAt = 2_000L
            )
        )

        val observed = dao.observeAll().first()
        assertEquals(listOf(newerId, olderId), observed.map { it.id })
        assertFalse(observed.first().pushedToHevy)
        assertNull(observed.first().hevyRoutineId)

        dao.markPushed(id = newerId, hevyRoutineId = "hevy-routine-42")
        val pushed = dao.getById(newerId)
        assertNotNull(pushed)
        assertTrue(pushed!!.pushedToHevy)
        assertEquals("hevy-routine-42", pushed.hevyRoutineId)

        dao.deleteById(olderId)
        assertNull(dao.getById(olderId))
        assertEquals(listOf(newerId), dao.observeAll().first().map { it.id })
    }

    @Test
    fun migration2To3_executesCleanlyAgainstV2Schema() {
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `workouts` (`id` TEXT NOT NULL, `name` TEXT, `startTime` INTEGER NOT NULL, `endTime` INTEGER, `notes` TEXT, `routineId` TEXT, `lastSynced` INTEGER NOT NULL, `needsSync` INTEGER NOT NULL, `isDeleted` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                        )
                    }

                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) = Unit
                }
            )
            .build()

        factory.create(config).use { openHelper ->
            val db = openHelper.writableDatabase
            db.execSQL(
                "INSERT INTO workouts (id, name, startTime, endTime, notes, routineId, lastSynced, needsSync, isDeleted) VALUES ('w1', 'Push', 1000, 2000, NULL, NULL, 1000, 0, 0)"
            )

            MIGRATION_2_3.migrate(db)

            val tables = mutableSetOf<String>()
            db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                while (cursor.moveToNext()) {
                    tables.add(cursor.getString(0))
                }
            }
            assertTrue("routine_folders" in tables)
            assertTrue("saved_plans" in tables)

            val indexes = mutableSetOf<String>()
            db.query("PRAGMA index_list(saved_plans)").use { cursor ->
                val nameCol = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameCol >= 0) {
                        indexes.add(cursor.getString(nameCol))
                    }
                }
            }
            assertTrue("index_saved_plans_createdAt" in indexes)

            db.execSQL(
                "INSERT INTO routine_folders (id, `index`, title, updatedAt, createdAt) VALUES (1, 0, 'Main', '2026-01-02T00:00:00Z', '2026-01-01T00:00:00Z')"
            )
            db.execSQL(
                "INSERT INTO saved_plans (title, exercisesJson, createdAt, pushedToHevy, hevyRoutineId) VALUES ('Plan A', '[]', 5000, 0, NULL)"
            )

            db.query("SELECT title FROM routine_folders WHERE id = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Main", cursor.getString(0))
            }
            db.query("SELECT title, pushedToHevy FROM saved_plans").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Plan A", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
            }
            db.query("SELECT name FROM workouts WHERE id = 'w1'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Push", cursor.getString(0))
            }
        }
    }
}
