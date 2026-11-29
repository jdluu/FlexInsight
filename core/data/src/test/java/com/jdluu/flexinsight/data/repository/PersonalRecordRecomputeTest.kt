package com.jdluu.flexinsight.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jdluu.flexinsight.TestApplication
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.local.FlexDatabase
import com.jdluu.flexinsight.data.local.entity.ExerciseEntity
import com.jdluu.flexinsight.data.local.entity.SetEntity
import com.jdluu.flexinsight.data.local.entity.WorkoutEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class PersonalRecordRecomputeTest {

    private lateinit var db: FlexDatabase
    private lateinit var repository: StatsMutationRepositoryImpl

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<TestApplication>(),
            FlexDatabase::class.java
        ).allowMainThreadQueries().build()
        repository = StatsMutationRepositoryImpl(db, CacheManager())
    }

    @After
    fun tearDown() = db.close()

    private suspend fun workout(id: String, start: Long, benchKg: Double, deleted: Boolean = false) {
        db.workoutDao().insertWorkout(
            WorkoutEntity(id, "Push", start, start + 3_600_000, null, null, isDeleted = deleted)
        )
        db.exerciseDao().insertExercise(ExerciseEntity("$id-e", id, "tmpl-bench", "Bench Press", null, null))
        db.setDao().insertSets(
            listOf(
                SetEntity("$id-s1", "$id-e", 1, benchKg - 20, 5, null, null, null, null, null),
                SetEntity("$id-s2", "$id-e", 2, benchKg, 5, null, null, null, null, null)
            )
        )
    }

    @Test
    fun `records are derived from stored workouts and listed newest first`() = runTest {
        workout("w1", start = 1_000, benchKg = 100.0)
        workout("w2", start = 2_000, benchKg = 105.0)
        workout("w3", start = 3_000, benchKg = 110.0)
        workout("gone", start = 4_000, benchKg = 200.0, deleted = true)

        repository.recomputePersonalRecords()

        val records = db.setDao().getRecentPRsFlow(10).first().map { it.id }
        assertEquals(listOf("w3-s2", "w2-s2"), records)
    }

    @Test
    fun `a resync replaces stale flags`() = runTest {
        workout("w1", start = 1_000, benchKg = 100.0)
        workout("w2", start = 2_000, benchKg = 105.0)
        repository.recomputePersonalRecords()

        // An earlier, heavier workout arrives later (an edit in Hevy), so w2 is no longer a record.
        workout("w0", start = 500, benchKg = 120.0)
        repository.recomputePersonalRecords()

        assertEquals(emptyList<String>(), db.setDao().getRecentPRsFlow(10).first().map { it.id })
    }
}
