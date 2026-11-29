package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.ExerciseHistory
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.fakes.FakeStatsRepository
import com.jdluu.flexinsight.fakes.FakeWorkoutRepository
import com.jdluu.flexinsight.fakes.TestDefaults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildWorkoutPlanPromptUseCaseTest {

    private val groups = mapOf(
        "Bench Press (Barbell)" to "Chest",
        "Lat Pulldown (Cable)" to "Back",
        "Seated Cable Row" to "Back",
        "Overhead Press (Barbell)" to "Shoulders",
        "Squat (Barbell)" to "Legs",
        "Leg Extension (Machine)" to "Legs"
    )

    private fun workouts(vararg sessions: List<String>) = FakeWorkoutRepository().apply {
        workoutsFlow.value = sessions.indices.map { TestDefaults.workout("w$it") }
        sessions.forEachIndexed { i, names ->
            exercisesByWorkout["w$i"] = names.mapIndexed { j, name -> TestDefaults.exercise("e$i-$j", "w$i", name) }
        }
    }

    @Test
    fun `lists the user's most logged exercises first and skips muscles under half recovered`() = runTest {
        val repo = workouts(
            listOf("Squat (Barbell)", "Bench Press (Barbell)", "Lat Pulldown (Cable)"),
            listOf("Squat (Barbell)", "Bench Press (Barbell)", "Seated Cable Row"),
            listOf("Squat (Barbell)", "Leg Extension (Machine)", "Overhead Press (Barbell)")
        )
        val stats = FakeStatsRepository().apply {
            recoveryToReturn = mapOf(MuscleGroup.LEGS to 0.34f, MuscleGroup.BACK to 0.60f)
        }

        val prompt = BuildWorkoutPlanPromptUseCase(repo, stats, FakeExercises(groups))().prompt

        assertEquals(AiTask.PLAN, prompt.task)
        val choices = prompt.text.substringAfter("## The user's exercises\n").substringBefore("\n\n").lines()
        assertEquals("1. Bench Press (Barbell)", choices.first())
        assertTrue(choices.none { it.contains("Squat") || it.contains("Leg Extension") })
        assertTrue(choices.any { it.endsWith("Lat Pulldown (Cable)") }) // 60% recovered stays available
        assertTrue(prompt.text.contains("- Still recovering: Legs 34%, Back 60%"))
    }

    @Test
    fun `keeps every exercise when filtering would leave too few to plan`() = runTest {
        val repo = workouts(listOf("Squat (Barbell)", "Leg Extension (Machine)", "Bench Press (Barbell)"))
        val stats = FakeStatsRepository().apply { recoveryToReturn = mapOf(MuscleGroup.LEGS to 0.2f) }

        val prompt = BuildWorkoutPlanPromptUseCase(repo, stats, FakeExercises(groups))().prompt

        assertTrue(prompt.text.contains(". Squat (Barbell)"))
        assertTrue(prompt.text.contains(". Bench Press (Barbell)"))
    }

    @Test
    fun `plans keep only exercises from the offered list, in its spelling`() {
        val request = BuildWorkoutPlanPromptUseCase.PlanRequest(
            prompt = com.jdluu.flexinsight.domain.ai.AiPrompt("x"),
            choices = listOf("Lat Pulldown (Cable)", "Bench Press (Barbell)")
        )
        val plan = com.jdluu.flexinsight.domain.ai.AiWorkoutPlan(
            listOf(
                com.jdluu.flexinsight.domain.ai.AiWorkoutPlan.PlannedExercise("Pull", 3, 8),
                com.jdluu.flexinsight.domain.ai.AiWorkoutPlan.PlannedExercise("lat pulldown (cable) ", 3, 10),
                com.jdluu.flexinsight.domain.ai.AiWorkoutPlan.PlannedExercise("Bench Press (Barbell)", 4, 6)
            )
        )
        assertEquals(
            listOf("Lat Pulldown (Cable) - 3 x 10", "Bench Press (Barbell) - 4 x 6"),
            request.validate(plan).asLines()
        )
    }

    @Test
    fun `structured plans pick exercises by number, and out-of-range numbers are dropped`() {
        val request = BuildWorkoutPlanPromptUseCase.PlanRequest(
            prompt = com.jdluu.flexinsight.domain.ai.AiPrompt("x"),
            choices = listOf("Lat Pulldown (Cable)", "Bench Press (Barbell)")
        )
        val plan = com.jdluu.flexinsight.domain.ai.AiWorkoutPlan(
            listOf(
                com.jdluu.flexinsight.domain.ai.AiWorkoutPlan.PlannedExercise("2", 4, 6),
                com.jdluu.flexinsight.domain.ai.AiWorkoutPlan.PlannedExercise("7", 3, 8),
                com.jdluu.flexinsight.domain.ai.AiWorkoutPlan.PlannedExercise("1", 3, 10)
            )
        )
        assertEquals(
            listOf("Bench Press (Barbell) - 4 x 6", "Lat Pulldown (Cable) - 3 x 10"),
            request.validate(plan).asLines()
        )
    }

    private class FakeExercises(private val groups: Map<String, String>) : ExerciseRepository {
        override suspend fun getMuscleGroupForExercise(exercise: Exercise): String? = groups[exercise.name]
        override fun invalidateApiService() = Unit
        override suspend fun getExerciseTemplateMapping(): Result<Map<String, String>> = Result.Success(emptyMap())
        override suspend fun getExerciseTemplateNameMapping(): Result<Map<String, String>> = Result.Success(emptyMap())
        override fun getExercisesByWorkoutId(workoutId: String): Flow<List<Exercise>> = emptyFlow()
        override fun getAllExercises(): Flow<List<Exercise>> = emptyFlow()
        override suspend fun getExercisesByWorkoutIdSuspend(workoutId: String): List<Exercise> = emptyList()
        override suspend fun getExerciseById(exerciseId: String): Exercise? = null
        override suspend fun getExerciseHistory(templateId: String): Result<ExerciseHistory> =
            Result.Error(ApiError.Unknown("not faked"))
    }
}
