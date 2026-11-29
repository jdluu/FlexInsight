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
    // A number, not a name: given names, the model sometimes answered with headings such as
    // "Push" or "Legs". A number in range always maps back to one of the user's exercises.
    @Guide(
        description = "The exercise's number in the numbered list of the user's exercises",
        minimum = 1.0,
        maximum = AiWorkoutPlan.MAX_CHOICES.toDouble()
    )
    val exerciseNumber: Int,
    @Guide(description = "Number of working sets", minimum = 1.0, maximum = AiWorkoutPlan.MAX_SETS.toDouble())
    val sets: Int,
    @Guide(description = "Repetitions per set", minimum = 1.0, maximum = AiWorkoutPlan.MAX_REPS.toDouble())
    val reps: Int
)

/** Exercise names are the chosen list numbers; `PlanRequest.validate` turns them into names. */
internal fun GeneratedPlan.toDomain(): AiWorkoutPlan = AiWorkoutPlan(
    exercises.map { AiWorkoutPlan.PlannedExercise(it.exerciseNumber.toString(), it.sets, it.reps) }
        .take(AiWorkoutPlan.MAX_EXERCISES)
)
