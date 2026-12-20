package com.jdluu.flexinsight.data.ai

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import com.jdluu.flexinsight.domain.ai.PromptBuilder
import com.jdluu.flexinsight.domain.health.HealthConnectDataSource
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.RoutineRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import com.jdluu.flexinsight.fakes.FakeStatsRepository
import com.jdluu.flexinsight.fakes.FakeUserPreferencesRepository
import com.jdluu.flexinsight.fakes.FakeWorkoutRepository
import com.jdluu.flexinsight.fakes.TestDefaults
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [HevyAiDataAccessor], including security regressions ensuring raw error messages
 * are not leaked into the AI prompt context.
 */
class HevyAiDataAccessorTest {

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `exercise query tokens are extracted from user message`() {
        val query = "How is my bench press progressing?"
        val tokens = query.lowercase().split(Regex("\\W+")).filter { it.length >= 4 }.toSet()
        assertTrue(tokens.contains("bench"))
        assertTrue(tokens.contains("press"))
    }

    @Test
    fun `buildContext does not leak raw ApiError Unknown message from exercise history failure`() = runTest {
        val baseWorkoutRepo = FakeWorkoutRepository()
        val workoutRepo = object : WorkoutQueryRepository by baseWorkoutRepo {
            override fun getWorkoutCount() = flowOf(1)
            override fun getRecentWorkouts(limit: Int) = flowOf(
                listOf(TestDefaults.workout("w1", name = "Push Day", startTime = 1_700_000_000_000L))
            )
        }
        val routineRepo = mockk<RoutineRepository> {
            every { getRoutines() } returns flowOf(emptyList())
        }
        val statsRepo: StatsQueryRepository = FakeStatsRepository()
        val exerciseRepo = mockk<ExerciseRepository> {
            every { getAllExercises() } returns flowOf(
                listOf(Exercise("ex-1", "w1", "tpl-bench", "Bench Press", null, null))
            )
            coEvery { getExerciseHistory("tpl-bench") } returns
                Result.Error(ApiError.Unknown("secret-sql-table / internal stack"))
        }
        val apiKeyManager = mockk<ApiKeyManager> {
            coEvery { hasApiKey() } returns true
        }
        val healthConnectDataSource = mockk<HealthConnectDataSource>()

        val accessor = HevyAiDataAccessor(
            workoutRepository = workoutRepo,
            routineRepository = routineRepo,
            statsRepository = statsRepo,
            exerciseRepository = exerciseRepo,
            userPreferences = FakeUserPreferencesRepository(),
            apiKeyManager = apiKeyManager,
            healthConnectDataSource = healthConnectDataSource,
            promptBuilder = PromptBuilder()
        )

        val snapshot = accessor.buildContext("How is my bench press progressing?")

        assertTrue(snapshot.usesLiveExerciseHistory)
        val questionContext = snapshot.questionContext
        assertNotNull(questionContext)
        assertTrue(questionContext!!.contains("Bench Press"))
        assertFalse(questionContext.contains("secret-sql-table"))
        assertFalse(questionContext.contains("internal stack"))
        assertFalse(snapshot.text.contains("secret-sql-table"))
        assertFalse(snapshot.text.contains("internal stack"))
    }
}
