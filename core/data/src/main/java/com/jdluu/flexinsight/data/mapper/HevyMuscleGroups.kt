package com.jdluu.flexinsight.data.mapper

import com.jdluu.flexinsight.domain.model.MuscleGroup

/**
 * Maps the `primary_muscle_group` values Hevy uses on exercise templates to FlexInsight's
 * seven muscle groups. Values with no clear group (`full_body`, `neck`, `other`) map to null so
 * the caller can fall back to the exercise name.
 */
object HevyMuscleGroups {

    private val groups: Map<String, MuscleGroup> = mapOf(
        "chest" to MuscleGroup.CHEST,
        "lats" to MuscleGroup.BACK,
        "upper_back" to MuscleGroup.BACK,
        "lower_back" to MuscleGroup.BACK,
        "traps" to MuscleGroup.BACK,
        "shoulders" to MuscleGroup.SHOULDERS,
        "biceps" to MuscleGroup.ARMS,
        "triceps" to MuscleGroup.ARMS,
        "forearms" to MuscleGroup.ARMS,
        "quadriceps" to MuscleGroup.LEGS,
        "hamstrings" to MuscleGroup.LEGS,
        "calves" to MuscleGroup.LEGS,
        "glutes" to MuscleGroup.LEGS,
        "abductors" to MuscleGroup.LEGS,
        "adductors" to MuscleGroup.LEGS,
        "abdominals" to MuscleGroup.CORE,
        "cardio" to MuscleGroup.CARDIO
    )

    fun toMuscleGroup(hevyPrimaryMuscle: String?): MuscleGroup? =
        hevyPrimaryMuscle?.trim()?.lowercase()?.let(groups::get)
}
