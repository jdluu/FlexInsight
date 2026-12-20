package com.jdluu.flexinsight.data.repository

import com.jdluu.flexinsight.TestApplication
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.data.api.FlexApiClient
import com.jdluu.flexinsight.data.api.FlexApiService
import com.jdluu.flexinsight.data.api.HevyJson
import com.jdluu.flexinsight.data.api.WorkoutCountResponse
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.local.dao.ExerciseDao
import com.jdluu.flexinsight.data.local.dao.SetDao
import com.jdluu.flexinsight.data.local.dao.WorkoutDao
import com.jdluu.flexinsight.data.model.ExerciseTemplateResponse
import com.jdluu.flexinsight.data.model.PaginatedExerciseTemplatesResponse
import com.jdluu.flexinsight.data.model.PaginatedRoutineFolderResponse
import com.jdluu.flexinsight.data.model.PaginatedRoutineResponse
import com.jdluu.flexinsight.data.model.PaginatedWorkoutEventsResponse
import com.jdluu.flexinsight.data.model.PaginatedWorkoutResponse
import com.jdluu.flexinsight.data.model.RoutineFolderResponse
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import com.jdluu.flexinsight.data.preferences.SyncPreferencesManager
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

/**
 * Security regression tests ensuring all Hevy API pagination loops enforce a bounded
 * maximum page cap and terminate immediately on empty or null page lists.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class PaginationCapSecurityTest {

    private lateinit var api: FlexApiService
    private lateinit var apiClient: FlexApiClient
    private lateinit var apiKeyManager: ApiKeyManager
    private lateinit var networkMonitor: NetworkMonitor

    @Before
    fun setUp() {
        api = mockk()
        apiClient = mockk { every { createApiService(any()) } returns api }
        apiKeyManager = mockk { coEvery { getApiKey() } returns "test-key" }
        networkMonitor = mockk { every { hasNetworkConnection() } returns true }
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `ExerciseRepositoryImpl terminates at MAX_PAGES when pageCount is Int MAX_VALUE`() = runTest {
        var pagesRequested = 0
        coEvery { api.getExerciseTemplates(any(), any()) } answers {
            val page = firstArg<Int>()
            pagesRequested++
            if (page > SAFETY_PAGE_LIMIT) {
                throw AssertionError("Exercise template pagination did not stop at MAX_PAGES (reached page $page)")
            }
            Response.success(
                PaginatedExerciseTemplatesResponse(
                    page = page,
                    pageCount = Int.MAX_VALUE,
                    exerciseTemplates = listOf(ExerciseTemplateResponse("t-$page", "Exercise $page", "chest"))
                )
            )
        }

        val repo = ExerciseRepositoryImpl(
            exerciseDao = mockk(relaxed = true),
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = CacheManager()
        )

        val result = repo.getExerciseTemplateMapping()

        assertTrue(result is Result.Success)
        assertTrue("Expected bounded pages <= $SAFETY_PAGE_LIMIT, got $pagesRequested", pagesRequested in 1..SAFETY_PAGE_LIMIT)
    }

    @Test
    fun `ExerciseRepositoryImpl stops immediately on empty or null page lists`() = runTest {
        for (templates in listOf(emptyList<ExerciseTemplateResponse>(), null)) {
            val localApi = mockk<FlexApiService>()
            coEvery { localApi.getExerciseTemplates(any(), any()) } returns Response.success(
                PaginatedExerciseTemplatesResponse(
                    page = 1,
                    pageCount = 10,
                    exerciseTemplates = templates
                )
            )
            val repo = ExerciseRepositoryImpl(
                exerciseDao = mockk(relaxed = true),
                apiKeyManager = apiKeyManager,
                networkMonitor = networkMonitor,
                apiClient = mockk { every { createApiService(any()) } returns localApi },
                cacheManager = CacheManager()
            )

            val result = repo.getExerciseTemplateMapping()

            assertTrue(result is Result.Success)
            coVerify(exactly = 1) { localApi.getExerciseTemplates(1, any()) }
            coVerify(exactly = 0) { localApi.getExerciseTemplates(2, any()) }
        }
    }

    @Test
    fun `RoutineRepositoryImpl syncRoutines terminates at MAX_PAGES when pageCount is Int MAX_VALUE`() = runTest {
        var pagesRequested = 0
        coEvery { api.getRoutines(any(), any()) } answers {
            val page = firstArg<Int>()
            pagesRequested++
            if (page > SAFETY_PAGE_LIMIT) {
                throw AssertionError("Routine pagination did not stop at MAX_PAGES (reached page $page)")
            }
            Response.success(
                HevyJson.decodeFromString(
                    PaginatedRoutineResponse.serializer(),
                    """{"page":$page,"page_count":${Int.MAX_VALUE},"routines":[${routineJson("r-$page", "Routine $page")}]}"""
                )
            )
        }
        val exerciseRepo = mockk<ExerciseRepository> {
            coEvery { getExerciseTemplateMapping() } returns Result.Success(emptyMap())
        }
        val repo = RoutineRepositoryImpl(
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = CacheManager(),
            exerciseRepository = exerciseRepo
        )

        val result = repo.syncRoutines()

        assertTrue(result is Result.Success)
        assertTrue("Expected bounded pages <= $SAFETY_PAGE_LIMIT, got $pagesRequested", pagesRequested in 1..SAFETY_PAGE_LIMIT)
    }

    @Test
    fun `RoutineRepositoryImpl syncRoutines stops immediately on empty or null page lists`() = runTest {
        val exerciseRepo = mockk<ExerciseRepository> {
            coEvery { getExerciseTemplateMapping() } returns Result.Success(emptyMap())
        }
        for (routinesJson in listOf("[]", "null")) {
            val localApi = mockk<FlexApiService>()
            coEvery { localApi.getRoutines(any(), any()) } returns Response.success(
                HevyJson.decodeFromString(
                    PaginatedRoutineResponse.serializer(),
                    """{"page":1,"page_count":10,"routines":$routinesJson}"""
                )
            )
            val repo = RoutineRepositoryImpl(
                apiKeyManager = apiKeyManager,
                networkMonitor = networkMonitor,
                apiClient = mockk { every { createApiService(any()) } returns localApi },
                cacheManager = CacheManager(),
                exerciseRepository = exerciseRepo
            )

            val result = repo.syncRoutines()

            assertTrue(result is Result.Success)
            coVerify(exactly = 1) { localApi.getRoutines(1, any()) }
            coVerify(exactly = 0) { localApi.getRoutines(2, any()) }
        }
    }

    @Test
    fun `RoutineRepositoryImpl getRoutineFolders terminates at MAX_PAGES when pageCount is Int MAX_VALUE`() = runTest {
        var pagesRequested = 0
        coEvery { api.getRoutineFolders(any(), any()) } answers {
            val page = firstArg<Int>()
            pagesRequested++
            if (page > SAFETY_PAGE_LIMIT) {
                throw AssertionError("Routine folder pagination did not stop at MAX_PAGES (reached page $page)")
            }
            Response.success(
                PaginatedRoutineFolderResponse(
                    page = page,
                    pageCount = Int.MAX_VALUE,
                    folders = listOf(
                        RoutineFolderResponse(
                            id = page,
                            title = "Folder $page",
                            index = page,
                            createdAt = "2026-01-01T00:00:00Z",
                            updatedAt = "2026-01-01T00:00:00Z"
                        )
                    )
                )
            )
        }
        val repo = RoutineRepositoryImpl(
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = CacheManager(),
            exerciseRepository = mockk()
        )

        val result = repo.getRoutineFolders()

        assertTrue(result is Result.Success)
        assertTrue("Expected bounded pages <= $SAFETY_PAGE_LIMIT, got $pagesRequested", pagesRequested in 1..SAFETY_PAGE_LIMIT)
    }

    @Test
    fun `RoutineRepositoryImpl getRoutineFolders stops immediately on empty or null page lists`() = runTest {
        for (folders in listOf(emptyList<RoutineFolderResponse>(), null)) {
            val localApi = mockk<FlexApiService>()
            coEvery { localApi.getRoutineFolders(any(), any()) } returns Response.success(
                PaginatedRoutineFolderResponse(
                    page = 1,
                    pageCount = 10,
                    folders = folders
                )
            )
            val repo = RoutineRepositoryImpl(
                apiKeyManager = apiKeyManager,
                networkMonitor = networkMonitor,
                apiClient = mockk { every { createApiService(any()) } returns localApi },
                cacheManager = CacheManager(),
                exerciseRepository = mockk()
            )

            val result = repo.getRoutineFolders()

            assertTrue(result is Result.Success)
            coVerify(exactly = 1) { localApi.getRoutineFolders(1, any()) }
            coVerify(exactly = 0) { localApi.getRoutineFolders(2, any()) }
        }
    }

    @Test
    fun `WorkoutMutationRepositoryImpl syncWorkouts terminates at MAX_PAGES when pageCount is Int MAX_VALUE`() = runTest {
        var pagesRequested = 0
        val workoutDao = mockk<WorkoutDao>(relaxed = true) {
            coEvery { getMostRecentSyncedTimestamp() } returns null
            coEvery { getWorkoutCount() } returns 0
        }
        coEvery { api.getWorkoutCount() } returns Response.success(WorkoutCountResponse(1))
        coEvery { api.getWorkouts(any(), any()) } answers {
            val page = firstArg<Int>()
            pagesRequested++
            if (page > SAFETY_PAGE_LIMIT) {
                throw AssertionError("Workout pagination did not stop at MAX_PAGES (reached page $page)")
            }
            Response.success(
                HevyJson.decodeFromString(
                    PaginatedWorkoutResponse.serializer(),
                    """{"page":$page,"page_count":${Int.MAX_VALUE},"workouts":[${workoutJson("w-$page")}]}"""
                )
            )
        }

        val repo = WorkoutMutationRepositoryImpl(
            workoutDao = workoutDao,
            exerciseDao = mockk<ExerciseDao>(relaxed = true),
            setDao = mockk<SetDao>(relaxed = true),
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = CacheManager(),
            syncPreferencesManager = mockk<SyncPreferencesManager>(relaxed = true)
        )

        val result = repo.syncWorkouts()

        assertTrue(result is Result.Success)
        assertTrue("Expected bounded pages <= $SAFETY_PAGE_LIMIT, got $pagesRequested", pagesRequested in 1..SAFETY_PAGE_LIMIT)
    }

    @Test
    fun `WorkoutMutationRepositoryImpl syncWorkoutsFromEvents terminates at MAX_PAGES when pageCount is Int MAX_VALUE`() = runTest {
        var pagesRequested = 0
        val workoutDao = mockk<WorkoutDao>(relaxed = true) {
            coEvery { getMostRecentSyncedTimestamp() } returns 1_700_000_000_000L
            coEvery { getWorkoutCount() } returns 1
        }
        coEvery { api.getWorkoutCount() } returns Response.success(WorkoutCountResponse(1))
        coEvery { api.getWorkoutEvents(any(), any(), any()) } answers {
            val page = firstArg<Int>()
            pagesRequested++
            if (page > SAFETY_PAGE_LIMIT) {
                throw AssertionError("Workout events pagination did not stop at MAX_PAGES (reached page $page)")
            }
            Response.success(
                HevyJson.decodeFromString(
                    PaginatedWorkoutEventsResponse.serializer(),
                    """{"page":$page,"page_count":${Int.MAX_VALUE},"events":[{"type":"updated","workout":${workoutJson("w-$page")}}]}"""
                )
            )
        }

        val repo = WorkoutMutationRepositoryImpl(
            workoutDao = workoutDao,
            exerciseDao = mockk<ExerciseDao>(relaxed = true),
            setDao = mockk<SetDao>(relaxed = true),
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = CacheManager(),
            syncPreferencesManager = mockk<SyncPreferencesManager>(relaxed = true)
        )

        val result = repo.syncWorkouts()

        assertTrue(result is Result.Success)
        assertTrue("Expected bounded pages <= $SAFETY_PAGE_LIMIT, got $pagesRequested", pagesRequested in 1..SAFETY_PAGE_LIMIT)
    }

    private fun routineJson(id: String, title: String) = """
        {"id":"$id","title":"$title","folder_id":null,
         "updated_at":"2026-11-20T10:00:00Z","created_at":"2026-11-01T10:00:00Z",
         "exercises":[]}
    """.trimIndent()

    private fun workoutJson(id: String) = """
        {"id":"$id","title":"Push","routine_id":null,"description":"",
         "start_time":"2026-11-27T17:00:00Z","end_time":"2026-11-27T18:20:00Z",
         "updated_at":"2026-11-27T18:21:00Z","created_at":"2026-11-27T18:21:00Z",
         "media":[],"exercises":[]}
    """.trimIndent()

    private companion object {
        const val SAFETY_PAGE_LIMIT = 500
    }
}
