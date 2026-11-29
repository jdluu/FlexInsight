package com.jdluu.flexinsight.domain.ai

data class AiContextSnapshot(
    /** The user's training data. Stays the same between questions, so it is sent as cached context. */
    val text: String,
    val hasWorkoutData: Boolean,
    val hasApiKey: Boolean,
    val workoutCount: Int,
    /** True when live Hevy exercise_history API was queried for this turn. */
    val usesLiveExerciseHistory: Boolean = false,
    /** Live exercise history for the current question only; sent with the question, not the context. */
    val questionContext: String? = null
)
