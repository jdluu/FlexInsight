package com.jdluu.flexinsight.data.repository

import com.jdluu.flexinsight.TestApplication
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.data.api.FlexApiClient
import com.jdluu.flexinsight.data.api.FlexApiService
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.local.dao.ExerciseDao
import com.jdluu.flexinsight.data.local.dao.SetDao
import com.jdluu.flexinsight.data.local.dao.WorkoutDao
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import com.jdluu.flexinsight.domain.model.CreateRoutineDraft
import com.jdluu.flexinsight.domain.model.CreateRoutineExerciseDraft
import com.jdluu.flexinsight.domain.model.CreateRoutineSetDraft
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.WorkoutMutationRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

/**
 * Security regression tests for repository-level input validation before hitting the Hevy API.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class RepositoryValidationSecurityTest {

    private lateinit var api: FlexApiService
    private lateinit var apiClient: FlexApiClient
    private lateinit var apiKeyManager: ApiKeyManager
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var routineRepository: RoutineRepositoryImpl
    private lateinit var exerciseRepository: ExerciseRepositoryImpl
    private lateinit var workoutQueryRepository: WorkoutQueryRepositoryImpl

    @Before
    fun setUp() {
        api = mockk(relaxed = true)
        apiClient = mockk { every { createApiService(any()) } returns api }
        apiKeyManager = mockk { coEvery { getApiKey() } returns "test-key" }
        networkMonitor = mockk { every { hasNetworkConnection() } returns true }

        val exerciseDao = mockk<ExerciseDao>(relaxed = true)
        val workoutDao = mockk<WorkoutDao>(relaxed = true) {
            coEvery { getWorkoutById(any()) } returns null
        }
        val setDao = mockk<SetDao>(relaxed = true)

        exerciseRepository = ExerciseRepositoryImpl(
            exerciseDao = exerciseDao,
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = CacheManager()
        )
        routineRepository = RoutineRepositoryImpl(
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = CacheManager(),
            exerciseRepository = mockk<ExerciseRepository> {
                coEvery { getExerciseTemplateMapping() } returns Result.Success(emptyMap())
            }
        )
        workoutQueryRepository = WorkoutQueryRepositoryImpl(
            workoutDao = workoutDao,
            exerciseDao = exerciseDao,
            setDao = setDao,
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            mutationRepository = mockk<WorkoutMutationRepository>(relaxed = true)
        )
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `createRoutine rejects invalid drafts with BadRequest without hitting network`() = runTest {
        val validSet = CreateRoutineSetDraft(type = "normal", weightKg = 80.0, reps = 8)
        val validExercise = CreateRoutineExerciseDraft(
            exerciseTemplateId = "tpl-bench",
            sets = listOf(validSet)
        )

        val invalidDrafts = listOf(
            "blank title" to CreateRoutineDraft(title = "   ", exercises = listOf(validExercise)),
            "empty exercises" to CreateRoutineDraft(title = "Push Day", exercises = emptyList()),
            "blank exerciseTemplateId" to CreateRoutineDraft(
                title = "Push Day",
                exercises = listOf(validExercise.copy(exerciseTemplateId = "  "))
            ),
            "empty sets" to CreateRoutineDraft(
                title = "Push Day",
                exercises = listOf(validExercise.copy(sets = emptyList()))
            ),
            "invalid set type" to CreateRoutineDraft(
                title = "Push Day",
                exercises = listOf(validExercise.copy(sets = listOf(validSet.copy(type = "super_invalid"))))
            ),
            "negative weight" to CreateRoutineDraft(
                title = "Push Day",
                exercises = listOf(validExercise.copy(sets = listOf(validSet.copy(weightKg = -5.0))))
            ),
            "NaN weight" to CreateRoutineDraft(
                title = "Push Day",
                exercises = listOf(validExercise.copy(sets = listOf(validSet.copy(weightKg = Double.NaN))))
            ),
            "infinite weight" to CreateRoutineDraft(
                title = "Push Day",
                exercises = listOf(validExercise.copy(sets = listOf(validSet.copy(weightKg = Double.POSITIVE_INFINITY))))
            ),
            "zero reps" to CreateRoutineDraft(
                title = "Push Day",
                exercises = listOf(validExercise.copy(sets = listOf(validSet.copy(reps = 0))))
            ),
            "negative reps" to CreateRoutineDraft(
                title = "Push Day",
                exercises = listOf(validExercise.copy(sets = listOf(validSet.copy(reps = -2))))
            )
        )

        for ((label, draft) in invalidDrafts) {
            val result = routineRepository.createRoutine(draft)
            assertEquals("Expected BadRequest for $label", Result.Error(ApiError.ClientError.BadRequest), result)
        }

        coVerify(exactly = 0) { api.createRoutine(any()) }
    }

    @Test
    fun `createRoutine accepts valid draft and hits network`() = runTest {
        coEvery { api.createRoutine(any()) } returns Response.success(
            """{"routine":{"id":"routine-123"}}""".toResponseBody("application/json".toMediaType())
        )
        val validDraft = CreateRoutineDraft(
            title = "Push Day",
            exercises = listOf(
                CreateRoutineExerciseDraft(
                    exerciseTemplateId = "tpl-bench",
                    sets = listOf(
                        CreateRoutineSetDraft(type = "warmup", weightKg = 40.0, reps = 10),
                        CreateRoutineSetDraft(type = "normal", weightKg = 80.0, reps = 8)
                    )
                )
            )
        )

        val result = routineRepository.createRoutine(validDraft)

        assertTrue(result is Result.Success)
        assertEquals("routine-123", (result as Result.Success).data)
        coVerify(exactly = 1) { api.createRoutine(any()) }
    }

    @Test
    fun `getRoutineById rejects blank IDs without hitting network`() = runTest {
        for (blankId in listOf("", "   ")) {
            val result = routineRepository.getRoutineById(blankId)
            assertEquals(Result.Error(ApiError.ClientError.BadRequest), result)
        }
        coVerify(exactly = 0) { api.getRoutineById(any()) }
    }

    @Test
    fun `getExerciseHistory rejects blank IDs without hitting network`() = runTest {
        for (blankId in listOf("", "   ")) {
            val result = exerciseRepository.getExerciseHistory(blankId)
            assertEquals(Result.Error(ApiError.ClientError.BadRequest), result)
        }
        coVerify(exactly = 0) { api.getExerciseHistory(any()) }
    }

    @Test
    fun `getWorkoutById rejects blank IDs without hitting network`() = runTest {
        for (blankId in listOf("", "   ")) {
            val result = workoutQueryRepository.getWorkoutById(blankId)
            assertEquals(Result.Error(ApiError.ClientError.BadRequest), result)
        }
        coVerify(exactly = 0) { api.getWorkoutById(any()) }
    }
}
