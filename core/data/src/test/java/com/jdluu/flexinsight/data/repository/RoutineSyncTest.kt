package com.jdluu.flexinsight.data.repository

import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.data.api.FlexApiClient
import com.jdluu.flexinsight.data.api.FlexApiService
import com.jdluu.flexinsight.data.api.HevyJson
import com.jdluu.flexinsight.data.api.HevyPageSize
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.model.PaginatedRoutineResponse
import com.jdluu.flexinsight.data.model.RoutineDetailResponse
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

/** Routine sync against payload shapes captured from the live Hevy API. */
class RoutineSyncTest {

    private lateinit var api: FlexApiService
    private lateinit var repository: RoutineRepositoryImpl

    @Before
    fun setUp() {
        api = mockk()
        val apiClient = mockk<FlexApiClient> { every { createApiService(any()) } returns api }
        val apiKeyManager = mockk<ApiKeyManager> { coEvery { getApiKey() } returns "test-key" }
        val networkMonitor = mockk<NetworkMonitor> { every { hasNetworkConnection() } returns true }
        val exerciseRepository = mockk<ExerciseRepository> {
            coEvery { getExerciseTemplateMapping() } returns Result.Success(emptyMap())
        }
        repository = RoutineRepositoryImpl(
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = CacheManager(),
            exerciseRepository = exerciseRepository
        )
    }

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `sync keeps list routines as-is within the page size cap and skips detail requests`() = runTest {
        coEvery { api.getRoutines(1, HevyPageSize.DEFAULT) } returns Response.success(
            HevyJson.decodeFromString(
                PaginatedRoutineResponse.serializer(),
                """{"page":1,"page_count":1,"routines":[${routineJson("r1", "Upper A")},${routineJson("r2", "Lower A")}]}"""
            )
        )

        val result = repository.syncRoutines()

        assertTrue(result is Result.Success)
        val routines = repository.getRoutines().first()
        assertEquals(listOf("Upper A", "Lower A"), routines.map { it.name })
        assertEquals(listOf(1, 1), routines.map { it.exerciseCount })
        coVerify(exactly = 0) { api.getRoutineById(any()) }
    }

    @Test
    fun `routine detail unwraps the routine field`() = runTest {
        coEvery { api.getRoutines(any(), any()) } returns Response.success(
            HevyJson.decodeFromString(
                PaginatedRoutineResponse.serializer(),
                """{"page":1,"page_count":1,"routines":[]}"""
            )
        )
        coEvery { api.getRoutineById("r7") } returns Response.success(
            HevyJson.decodeFromString(
                RoutineDetailResponse.serializer(),
                """{"routine":${routineJson("r7", "Deload")}}"""
            )
        )

        val result = repository.getRoutineById("r7")

        assertTrue(result is Result.Success)
        assertEquals("Deload", (result as Result.Success).data.name)
    }

    private fun routineJson(id: String, title: String) = """
        {"id":"$id","title":"$title","folder_id":null,
         "updated_at":"2026-11-20T10:00:00Z","created_at":"2026-11-01T10:00:00Z",
         "exercises":[{"index":0,"title":"Deadlift (Barbell)","rest_seconds":180,"notes":"",
           "exercise_template_id":"C6272009","superset_id":null,
           "sets":[{"index":0,"type":"normal","weight_kg":140,"reps":5,"distance_meters":null,
             "duration_seconds":null,"custom_metric":null}]}]}
    """.trimIndent()
}
