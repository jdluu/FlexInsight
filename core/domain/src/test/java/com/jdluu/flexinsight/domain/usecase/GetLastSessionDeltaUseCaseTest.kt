package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.ExerciseHistory
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.fakes.FakeWorkoutRepository
import com.jdluu.flexinsight.fakes.TestDefaults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GetLastSessionDeltaUseCaseTest {

    private val now = 20_000_000_000L
    private val dayMs = 24L * 60L * 60L * 1000L

    private class FakeExerciseRepository(
        private val groupsByName: Map<String, String> = emptyMap(),
        private val throwOnLookup: Boolean = false
    ) : ExerciseRepository {
        override fun invalidateApiService() {}
        override suspend fun getExerciseTemplateMapping() = Result.Success(emptyMap<String, String>())
        override suspend fun getExerciseTemplateNameMapping() = Result.Success(emptyMap<String, String>())
        override suspend fun getMuscleGroupForExercise(exercise: Exercise): String? {
            if (throwOnLookup) throw IllegalStateException("template cache unavailable")
            return groupsByName[exercise.name]
        }
        override fun getExercisesByWorkoutId(workoutId: String): Flow<List<Exercise>> = emptyFlow()
        override fun getAllExercises(): Flow<List<Exercise>> = emptyFlow()
        override suspend fun getExercisesByWorkoutIdSuspend(workoutId: String): List<Exercise> = emptyList()
        override suspend fun getExerciseById(exerciseId: String): Exercise? = null
        override suspend fun getExerciseHistory(templateId: String): Result<ExerciseHistory> =
            Result.Error(ApiError.Unknown("unused"))
    }

    @Test
    fun `returns null when repository has no active workouts`() = runTest {
        val workouts = FakeWorkoutRepository().apply {
            workoutsFlow.value = listOf(TestDefaults.workout("w1", isDeleted = true))
        }
        val useCase = GetLastSessionDeltaUseCase(workouts, FakeExerciseRepository())

        assertNull(useCase(nowMillis = now))
    }

    @Test
    fun `computes PRs, improved and stalled lifts, and 7-day under-trained muscles`() = runTest {
        val workouts = FakeWorkoutRepository().apply {
            workoutsFlow.value = listOf(
                TestDefaults.workout("w1", name = "Upper A", startTime = now - 8 * dayMs),
                TestDefaults.workout("w2", name = "Upper B", startTime = now - dayMs)
            )
            exercisesByWorkout["w1"] = listOf(
                TestDefaults.exercise("e1-bench", "w1", "Bench Press"),
                TestDefaults.exercise("e1-row", "w1", "Pendlay Row")
            )
            exercisesByWorkout["w2"] = listOf(
                TestDefaults.exercise("e2-bench", "w2", "Bench Press"),
                TestDefaults.exercise("e2-row", "w2", "Pendlay Row"),
                TestDefaults.exercise("e2-lat", "w2", "Lateral Raise")
            )
            setsByExercise["e1-bench"] = listOf(TestDefaults.set("s1", "e1-bench", weight = 100.0, reps = 5))
            setsByExercise["e1-row"] = listOf(TestDefaults.set("s2", "e1-row", weight = 90.0, reps = 8))
            // Bench hits a weight PR (105 > 100) and volume improves (525 vs 500, +5%).
            setsByExercise["e2-bench"] = listOf(TestDefaults.set("s3", "e2-bench", weight = 105.0, reps = 5))
            // Row regresses (720 -> 540, -25%).
            setsByExercise["e2-row"] = listOf(TestDefaults.set("s4", "e2-row", weight = 90.0, reps = 6))
            // Lateral Raise marked directly as persisted PR.
            setsByExercise["e2-lat"] = listOf(
                TestDefaults.set("s5", "e2-lat", weight = 15.0, reps = 12).copy(isPersonalRecord = true)
            )
        }
        val exercises = FakeExerciseRepository(
            groupsByName = mapOf(
                "Bench Press" to "Chest",
                "Pendlay Row" to "Back",
                "Lateral Raise" to "Shoulders"
            )
        )

        val delta = GetLastSessionDeltaUseCase(workouts, exercises)(nowMillis = now)!!

        assertEquals("w2", delta.workoutId)
        assertEquals("Upper B", delta.workoutTitle)
        assertEquals(2, delta.prCount)
        assertEquals(listOf("Bench Press", "Lateral Raise"), delta.topPrNames)
        assertEquals(1, delta.improvedCount)
        assertEquals(listOf("Pendlay Row"), delta.stalledLifts)
        assertEquals(
            listOf(MuscleGroup.ARMS, MuscleGroup.LEGS, MuscleGroup.CORE),
            delta.underTrainedMuscles
        )
    }

    @Test
    fun `falls back gracefully when exercise muscle group lookup throws`() = runTest {
        val workouts = FakeWorkoutRepository().apply {
            workoutsFlow.value = listOf(TestDefaults.workout("w1", name = "Session", startTime = now - dayMs))
            exercisesByWorkout["w1"] = listOf(TestDefaults.exercise("e1", "w1", "Chest Fly"))
            setsByExercise["e1"] = listOf(TestDefaults.set("s1", "e1", weight = 20.0, reps = 10))
        }
        val exercises = FakeExerciseRepository(throwOnLookup = true)

        val delta = GetLastSessionDeltaUseCase(workouts, exercises)(nowMillis = now)!!

        // Falls back to MuscleGroup.fromString("Chest Fly") -> CHEST trained.
        assertTrue(MuscleGroup.CHEST !in delta.underTrainedMuscles)
        assertTrue(MuscleGroup.LEGS in delta.underTrainedMuscles)
    }
}
