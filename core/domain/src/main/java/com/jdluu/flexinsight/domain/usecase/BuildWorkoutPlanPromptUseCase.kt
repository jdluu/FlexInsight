package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan
import com.jdluu.flexinsight.domain.ai.InsightPrompts
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Builds the Planner's AI workout request from the user's own training: the exercises they log
 * most, the recent push/pull/legs split, and which muscles are still recovering.
 *
 * Exercises for muscle groups under half recovered are left out of the list the model may choose
 * from. Gemini Nano does not reliably follow "avoid these muscles", so the app enforces it.
 */
class BuildWorkoutPlanPromptUseCase @Inject constructor(
    private val workoutQueryRepository: WorkoutQueryRepository,
    private val statsQueryRepository: StatsQueryRepository,
    private val exerciseRepository: ExerciseRepository
) {
    /** The request, plus the exercise names the model was allowed to choose from. */
    data class PlanRequest(val prompt: AiPrompt, val choices: List<String>) {
        /**
         * Keeps only planned exercises that are one of [choices]: given by their 1-based number in
         * the list (structured output) or by their exact name, ignoring case (text fallback).
         */
        fun validate(plan: AiWorkoutPlan): AiWorkoutPlan {
            val allowed = choices.associateBy { it.lowercase() }
            return AiWorkoutPlan(
                plan.exercises.mapNotNull { planned ->
                    val key = planned.name.trim()
                    val name = key.toIntOrNull()?.let { choices.getOrNull(it - 1) } ?: allowed[key.lowercase()]
                    name?.let { planned.copy(name = it) }
                }.distinctBy { it.name }
            )
        }
    }

    suspend operator fun invoke(): PlanRequest {
        val recovery = runCatching { statsQueryRepository.getMuscleRecoveryStatus() }.getOrDefault(emptyMap())
        val fatigued = recovery.filterValues { it < FATIGUED_BELOW }.keys.map { it.displayName }.toSet()

        val recent = workoutQueryRepository.getRecentWorkouts(limit = RECENT_WORKOUTS).first()
            .filterNot { it.isDeleted }
        val ranked = workoutQueryRepository.getExercisesByWorkoutIds(recent.map { it.id })
            .groupBy { it.name }
            .entries
            .sortedByDescending { it.value.size }
        val fresh = ranked.filter { (_, logged) ->
            exerciseRepository.getMuscleGroupForExercise(logged.first()) !in fatigued
        }
        // With too few left, a plan is still better than none; the recovery list still guides it.
        val knownExercises = (if (fresh.size >= MIN_EXERCISE_CHOICES) fresh else ranked)
            .take(MAX_EXERCISE_CHOICES)
            .map { it.key }

        val balance = runCatching { statsQueryRepository.getVolumeBalance(weeks = 4) }.getOrNull()
        val recovering = recovery
            .filterValues { it < RECOVERING_BELOW }
            .map { (group, fraction) -> InsightPrompts.MuscleReadiness(group.displayName, (fraction * 100).roundToInt()) }

        val prompt = AiPrompt(
            text = InsightPrompts.workoutPlan(
                knownExercises = knownExercises,
                recovering = recovering,
                pushShare = balance?.push?.let { (it * 100).roundToInt() },
                pullShare = balance?.pull?.let { (it * 100).roundToInt() },
                legsShare = balance?.legs?.let { (it * 100).roundToInt() }
            ),
            task = AiTask.PLAN
        )
        return PlanRequest(prompt, knownExercises)
    }

    private companion object {
        const val RECENT_WORKOUTS = 30
        const val MAX_EXERCISE_CHOICES = AiWorkoutPlan.MAX_CHOICES
        const val RECOVERING_BELOW = 0.70f
        const val FATIGUED_BELOW = 0.50f
        const val MIN_EXERCISE_CHOICES = 4
    }
}
