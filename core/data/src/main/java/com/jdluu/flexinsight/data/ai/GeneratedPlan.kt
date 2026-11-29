package com.jdluu.flexinsight.data.ai

import com.google.mlkit.genai.schema.annotations.Generable
import com.google.mlkit.genai.schema.annotations.Guide
import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan

/**
 * Structured-output shape for a planned workout. The schema compiler turns these into the schema
 * Gemini Nano must follow, so sets and reps always come back as numbers in range.
 */
@Generable("A workout for today")
data class GeneratedPlan(
    @Guide(description = "The exercises, in the order to do them", minItems = 1, maxItems = AiWorkoutPlan.MAX_EXERCISES)
    val exercises: List<GeneratedExercise>
)

@Generable("One exercise in the workout")
data class GeneratedExercise(
    @Guide(description = "Exercise name, written exactly as in the list of the user's exercises")
    val name: String,
    @Guide(description = "Number of working sets", minimum = 1.0, maximum = AiWorkoutPlan.MAX_SETS.toDouble())
    val sets: Int,
    @Guide(description = "Repetitions per set", minimum = 1.0, maximum = AiWorkoutPlan.MAX_REPS.toDouble())
    val reps: Int
)

internal fun GeneratedPlan.toDomain(): AiWorkoutPlan = AiWorkoutPlan(
    exercises.map { AiWorkoutPlan.PlannedExercise(it.name.trim(), it.sets, it.reps) }
        .filter { it.name.isNotEmpty() }
        .take(AiWorkoutPlan.MAX_EXERCISES)
)
