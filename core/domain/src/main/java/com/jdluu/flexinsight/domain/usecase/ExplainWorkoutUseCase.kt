package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.ai.PromptSanitizer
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
        val safeTitle = workout.name?.let { PromptSanitizer.sanitizeField(it) }
        val sb = StringBuilder()
        sb.appendLine("## Task")
        sb.appendLine("Explain this completed workout in 3 parts: highlights, progression against the training data, and one tip.")
        sb.appendLine()
        sb.appendLine("## Workout")
        sb.appendLine("Title: $safeTitle")
        exercises.forEach { ex ->
            sb.appendLine("Exercise: ${PromptSanitizer.sanitizeField(ex.name)}")
            workoutQueryRepository.getSetsByExerciseId(ex.id).forEach { set ->
                sb.appendLine("  - ${set.weight}kg x ${set.reps} reps RPE ${set.rpe ?: "-"}")
            }
        }

        val snapshot = buildAiContextUseCase(userQuery = safeTitle ?: "workout")
        snapshot.questionContext?.let { sb.appendLine().appendLine(PromptSanitizer.sanitizeTagInjection(it)) }

        return aiClient.generate(AiPrompt(text = sb.toString().trim(), task = AiTask.REPORT, context = snapshot.text))
    }
}
