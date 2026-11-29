package com.jdluu.flexinsight.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.data.api.FlexApiClient
import com.jdluu.flexinsight.data.api.FlexApiService
import com.jdluu.flexinsight.data.api.HevyPageSize
import com.jdluu.flexinsight.data.api.WorkoutCountResponse
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.local.FlexDatabase
import com.jdluu.flexinsight.data.model.PaginatedWorkoutEventsResponse
import com.jdluu.flexinsight.data.model.PaginatedWorkoutResponse
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import com.jdluu.flexinsight.data.preferences.SyncPreferencesManager
import com.jdluu.flexinsight.data.sync.SyncManager
import com.jdluu.flexinsight.TestApplication
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

/**
 * Sync against payloads shaped like Hevy's real responses (captured from the live API):
 * list pages carry full workouts, "updated" events carry the workout and no top-level id,
 * and "deleted" events carry the removed workout's id in `id`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class WorkoutSyncTest {

    private val gson = Gson()
    private lateinit var db: FlexDatabase
    private lateinit var api: FlexApiService
    private lateinit var syncPreferences: SyncPreferencesManager
    private lateinit var repository: WorkoutMutationRepositoryImpl

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            FlexDatabase::class.java
        ).allowMainThreadQueries().build()

        api = mockk()
        val apiClient = mockk<FlexApiClient> { every { createApiService(any()) } returns api }
        val apiKeyManager = mockk<ApiKeyManager> { coEvery { getApiKey() } returns "test-key" }
        val networkMonitor = mockk<NetworkMonitor> { every { hasNetworkConnection() } returns true }
        syncPreferences = mockk { coEvery { recordDeletedWorkout() } just Runs }

        repository = WorkoutMutationRepositoryImpl(
            workoutDao = db.workoutDao(),
            exerciseDao = db.exerciseDao(),
            setDao = db.setDao(),
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = CacheManager(),
            syncManager = mockk<SyncManager>(relaxed = true),
            syncPreferencesManager = syncPreferences
        )
    }

    @After
    fun tearDown() {
        db.close()
        unmockkAll()
    }

    @Test
    fun `full sync saves list pages directly without per-workout requests`() = runTest {
        coEvery { api.getWorkoutCount() } returns Response.success(WorkoutCountResponse(2))
        coEvery { api.getWorkouts(1, HevyPageSize.DEFAULT) } returns
            Response.success(page(page = 1, pageCount = 2, workoutJson("w1", "Push")))
        coEvery { api.getWorkouts(2, HevyPageSize.DEFAULT) } returns
            Response.success(page(page = 2, pageCount = 2, workoutJson("w2", "Pull")))

        val result = repository.syncWorkouts()

        assertTrue(result is Result.Success)
        assertEquals(2, db.workoutDao().getWorkoutCount())
        assertEquals(1, db.exerciseDao().getExercisesByWorkoutId("w1").size)
        coVerify(exactly = 0) { api.getWorkoutById(any()) }
    }

    @Test
    fun `incremental sync applies updated events from the embedded workout`() = runTest {
        seedOneSyncedWorkout(id = "w1", title = "Push")
        // Remote count equal to local keeps this on the incremental (events) path.
        coEvery { api.getWorkoutCount() } returns Response.success(WorkoutCountResponse(1))
        coEvery { api.getWorkoutEvents(1, HevyPageSize.DEFAULT, any()) } returns Response.success(
            events(
                """{"type":"updated","workout":${workoutJson("w1", "Push (edited)")}}""",
                """{"type":"updated","workout":${workoutJson("w2", "Legs")}}"""
            )
        )

        val result = repository.syncWorkouts()

        assertTrue(result is Result.Success)
        assertEquals("Push (edited)", db.workoutDao().getWorkoutById("w1")?.name)
        assertNotNull(db.workoutDao().getWorkoutById("w2"))
        coVerify(exactly = 0) { api.getWorkoutById(any()) }
        coVerify(exactly = 0) { api.getWorkouts(any(), any()) }
    }

    @Test
    fun `deleted events soft-delete by the event id`() = runTest {
        seedOneSyncedWorkout(id = "w1", title = "Push")
        coEvery { api.getWorkoutCount() } returns Response.success(WorkoutCountResponse(0))
        coEvery { api.getWorkoutEvents(1, HevyPageSize.DEFAULT, any()) } returns Response.success(
            events("""{"type":"deleted","id":"w1","deleted_at":"2026-11-28T10:00:00Z"}""")
        )

        val result = repository.syncWorkouts()

        assertTrue(result is Result.Success)
        assertEquals(true, db.workoutDao().getWorkoutById("w1")?.isDeleted)
        coVerify(exactly = 1) { syncPreferences.recordDeletedWorkout() }
    }

    @Test
    fun `every list request stays within Hevy's page size cap`() = runTest {
        coEvery { api.getWorkoutCount() } returns Response.success(WorkoutCountResponse(1))
        coEvery { api.getWorkouts(any(), any()) } returns
            Response.success(page(page = 1, pageCount = 1, workoutJson("w1", "Push")))

        repository.syncWorkouts()

        coVerify { api.getWorkouts(1, HevyPageSize.DEFAULT) }
        coVerify(exactly = 0) { api.getWorkouts(any(), more(HevyPageSize.DEFAULT)) }
    }

    private suspend fun seedOneSyncedWorkout(id: String, title: String) {
        coEvery { api.getWorkoutCount() } returns Response.success(WorkoutCountResponse(1))
        coEvery { api.getWorkouts(1, HevyPageSize.DEFAULT) } returns
            Response.success(page(page = 1, pageCount = 1, workoutJson(id, title)))
        assertTrue(repository.syncWorkouts() is Result.Success)
        // Only the calls made by the sync under test should count in its verifications.
        clearMocks(api, answers = false, recordedCalls = true, verificationMarks = true)
    }

    private fun page(page: Int, pageCount: Int, vararg workouts: String): PaginatedWorkoutResponse =
        gson.fromJson(
            """{"page":$page,"page_count":$pageCount,"workouts":[${workouts.joinToString(",")}]}""",
            PaginatedWorkoutResponse::class.java
        )

    private fun events(vararg events: String): PaginatedWorkoutEventsResponse =
        gson.fromJson(
            """{"page":1,"page_count":1,"events":[${events.joinToString(",")}]}""",
            PaginatedWorkoutEventsResponse::class.java
        )

    private fun workoutJson(id: String, title: String) = """
        {
          "id": "$id",
          "title": "$title",
          "routine_id": null,
          "description": "",
          "start_time": "2026-11-27T17:00:00Z",
          "end_time": "2026-11-27T18:20:00Z",
          "updated_at": "2026-11-27T18:21:00Z",
          "created_at": "2026-11-27T18:21:00Z",
          "media": [],
          "exercises": [
            {
              "index": 0,
              "title": "Bench Press (Barbell)",
              "notes": "",
              "exercise_template_id": "79D0BB3A",
              "superset_id": null,
              "sets": [
                {"index": 0, "type": "normal", "weight_kg": 100, "reps": 5, "distance_meters": null,
                 "duration_seconds": null, "rpe": 8, "custom_metric": null}
              ]
            }
          ]
        }
    """.trimIndent()
}
