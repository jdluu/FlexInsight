package com.jdluu.flexinsight.data.mapper

import com.jdluu.flexinsight.data.model.ExerciseHistoryResponse
import com.jdluu.flexinsight.data.model.ExerciseTemplateResponse
import com.jdluu.flexinsight.domain.calc.OneRepMaxCalculator
import com.jdluu.flexinsight.domain.model.ExerciseHistory
import com.jdluu.flexinsight.domain.model.ExerciseHistoryEntry
import com.jdluu.flexinsight.domain.model.ExerciseHistorySet
import com.jdluu.flexinsight.domain.model.ExerciseTemplate

/**
 * Pure mapper for exercise template and history API responses to domain models.
 */
object ExerciseMapper {

    fun toExerciseTemplate(response: ExerciseTemplateResponse): ExerciseTemplate {
        return ExerciseTemplate(
            id = response.id,
            name = response.title,
            muscleGroup = HevyMuscleGroups.toMuscleGroup(response.muscleGroup)?.displayName
        )
    }

    /**
     * Groups Hevy's one-row-per-set history into one entry per workout, keeping Hevy's
     * newest-first order. Warm-up sets are dropped: they are not what a lifter means by history.
     */
    fun toExerciseHistory(templateId: String, response: ExerciseHistoryResponse): ExerciseHistory {
        val workingSets = response.sets.orEmpty().filter { it.setType != WARMUP_SET_TYPE }
        val history = workingSets.groupBy { it.workoutId }.map { (workoutId, rows) ->
            val first = rows.first()
            ExerciseHistoryEntry(
                id = workoutId,
                workoutId = workoutId,
                exerciseTemplateId = first.exerciseTemplateId ?: templateId,
                name = first.workoutTitle.orEmpty(),
                date = first.workoutStartTime,
                sets = rows.map { ExerciseHistorySet(weightKg = it.weightKg, reps = it.reps) },
                volume = rows.sumOf { (it.weightKg ?: 0.0) * (it.reps ?: 0) },
                oneRepMax = rows.mapNotNull { OneRepMaxCalculator.epleyKg(it.weightKg, it.reps) }.maxOrNull()
            )
        }
        return ExerciseHistory(exerciseId = templateId, history = history)
    }

    private const val WARMUP_SET_TYPE = "warmup"
}
