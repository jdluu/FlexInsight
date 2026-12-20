package com.jdluu.flexinsight.domain.ai

/** A workout the model planned, exercise by exercise, before it is matched to Hevy templates. */
data class AiWorkoutPlan(val exercises: List<PlannedExercise>) {
    data class PlannedExercise(val name: String, val sets: Int, val reps: Int)

    /** One line per exercise, as the plan preview shows it. */
    fun asLines(): List<String> = exercises.map { "${it.name} - ${it.sets} x ${it.reps}" }

    companion object {
        const val MAX_EXERCISES = 6
        const val MAX_SETS = 6
        const val MAX_REPS = 30

        /** How many of the user's exercises a plan may choose from, numbered 1 to this. */
        const val MAX_CHOICES = 25

        /**
         * Reads a plan from plain text, one "Name - sets x reps" line per exercise, for phones
         * without structured output. Lines without numeric sets and reps are skipped.
         */
        fun parse(text: String): AiWorkoutPlan = AiWorkoutPlan(
            text.lines().mapNotNull { line ->
                LINE.find(line.trim())?.let { match ->
                    val sets = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                    val reps = match.groupValues[3].toIntOrNull() ?: return@mapNotNull null
                    PlannedExercise(match.groupValues[1].trim(), sets.coerceIn(1, MAX_SETS), reps.coerceIn(1, MAX_REPS))
                }
            }.take(MAX_EXERCISES)
        )

        private val LINE = Regex(
            """(?i)^(?:[-*•]|\d+[.)])?\s*([A-Za-z][A-Za-z0-9\s\-'/()]+?)\s*(?:[-:–]\s*)?(\d+)\s*[x×]\s*(\d+)"""
        )
    }
}
