package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import javax.inject.Inject

class ExplainWorkoutUseCase @Inject constructor(
    private val workoutQueryRepository: WorkoutQueryRepository,
    private val aiClient: FlexAIClient,
    private val buildAiContextUseCase: BuildAiContextUseCase
) {
    suspend operator fun invoke(workoutId: String): Result<String> {
        val workout = (workoutQueryRepository.getWorkoutById(workoutId) as? Result.Success)?.data
            ?: return Result.Error(com.jdluu.flexinsight.core.errors.ApiError.Unknown("Workout not found"))

        val exercises = workoutQueryRepository.getExercisesByWorkoutId(workoutId)
        val sb = StringBuilder()
        sb.appendLine("Explain this completed workout:")
        sb.appendLine("Title: ${workout.name}")
        exercises.forEach { ex ->
            sb.appendLine("Exercise: ${ex.name}")
            workoutQueryRepository.getSetsByExerciseId(ex.id).forEach { set ->
                sb.appendLine("  - ${set.weight}kg x ${set.reps} reps RPE ${set.rpe ?: "-"}")
            }
        }

        val context = buildAiContextUseCase(userQuery = workout.name ?: "workout").text
        val prompt = "$context\n\n${sb}\n\nProvide a concise analysis: highlights, progression, and one actionable tip."

        return aiClient.generateResponse(prompt)
    }
}
