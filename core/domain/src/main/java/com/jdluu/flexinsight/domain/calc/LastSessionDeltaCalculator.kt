package com.jdluu.flexinsight.domain.calc

import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.LastSessionDelta
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.model.Set
import com.jdluu.flexinsight.domain.model.Workout

/**
 * Pure post-session delta math: compares the latest non-deleted workout's lifts against
 * their immediately preceding session, summarizes PRs hit in that session, and identifies
 * primary muscle groups with zero working sets over the last 7 days.
 */
object LastSessionDeltaCalculator {

    const val SEVEN_DAYS_MS: Long = 7L * 24L * 60L * 60L * 1000L
    const val IMPROVED_CHANGE_PERCENT: Double = 2.0
    const val STALLED_CHANGE_PERCENT: Double = -2.0

    private val PRIMARY_MUSCLE_GROUPS: List<MuscleGroup> =
        MuscleGroup.entries.filter { it != MuscleGroup.CARDIO }

    /**
     * Computes [LastSessionDelta] for the latest non-deleted workout in [workouts], or `null`
     * when no non-deleted workout exists.
     *
     * @param workouts All available workouts (soft-deleted entries are ignored).
     * @param exercises Exercises belonging to [workouts].
     * @param sets Sets belonging to [exercises].
     * @param personalRecordSetIds Set IDs recognized as personal records.
     * @param exerciseMuscleGroups Optional resolved primary [MuscleGroup] keyed by [Exercise.id].
     *   Falls back to [MuscleGroup.fromString] on [Exercise.name] when absent.
     * @param nowMillis Reference timestamp for the 7-day muscle coverage window.
     */
    fun compute(
        workouts: List<Workout>,
        exercises: List<Exercise>,
        sets: List<Set>,
        personalRecordSetIds: kotlin.collections.Set<String>,
        exerciseMuscleGroups: Map<String, MuscleGroup> = emptyMap(),
        nowMillis: Long
    ): LastSessionDelta? {
        val activeWorkouts = workouts
            .filter { !it.isDeleted }
            .sortedWith(compareByDescending<Workout> { it.startTime }.thenByDescending { it.id })
        val latestWorkout = activeWorkouts.firstOrNull() ?: return null

        val exercisesByWorkout = exercises.groupBy { it.workoutId }
        val setsByExercise = sets.groupBy { it.exerciseId }
        val latestExercises = exercisesByWorkout[latestWorkout.id].orEmpty()

        val prExerciseNames = mutableListOf<String>()
        var prCount = 0
        latestExercises.forEach { exercise ->
            val exerciseSets = setsByExercise[exercise.id].orEmpty()
            val prHits = exerciseSets.count { it.id in personalRecordSetIds }
            if (prHits > 0) {
                prCount += prHits
                prExerciseNames += exercise.name
            }
        }

        val priorWorkouts = activeWorkouts.drop(1)
        val priorBestByWorkoutAndKey = priorWorkouts.map { prior ->
            val keyToBest = mutableMapOf<String, Double>()
            exercisesByWorkout[prior.id].orEmpty().forEach { ex ->
                val key = exerciseKey(ex)
                val best = PersonalRecordCalculator.bestSetVolume(setsByExercise[ex.id].orEmpty())
                val existing = keyToBest[key]
                if (existing == null || best > existing) {
                    keyToBest[key] = best
                }
            }
            keyToBest
        }

        val latestLifts = linkedMapOf<String, Pair<String, Double>>()
        latestExercises.forEach { exercise ->
            val key = exerciseKey(exercise)
            val best = PersonalRecordCalculator.bestSetVolume(setsByExercise[exercise.id].orEmpty())
            val existing = latestLifts[key]
            if (existing == null || best > existing.second) {
                latestLifts[key] = (existing?.first ?: exercise.name) to best
            }
        }

        var improvedCount = 0
        val stalledLifts = mutableListOf<String>()
        latestLifts.forEach { (key, nameAndBest) ->
            val (name, latestBest) = nameAndBest
            val prevBest = priorBestByWorkoutAndKey.firstNotNullOfOrNull { it[key] } ?: return@forEach
            if (prevBest <= 0.0) return@forEach

            val changePercent = VolumeCalculator.changePercent(latestBest, prevBest)
            when {
                changePercent >= IMPROVED_CHANGE_PERCENT -> improvedCount++
                changePercent <= STALLED_CHANGE_PERCENT -> stalledLifts += name
            }
        }

        val windowStart = nowMillis - SEVEN_DAYS_MS
        val trainedMuscles = mutableSetOf<MuscleGroup>()
        activeWorkouts
            .filter { it.startTime in windowStart..nowMillis }
            .forEach { workout ->
                exercisesByWorkout[workout.id].orEmpty().forEach { exercise ->
                    val workingSetCount = setsByExercise[exercise.id].orEmpty().count(::isWorkingSet)
                    if (workingSetCount > 0) {
                        val muscleGroup = exerciseMuscleGroups[exercise.id]
                            ?: MuscleGroup.fromString(exercise.name)
                        if (muscleGroup != null && muscleGroup != MuscleGroup.CARDIO) {
                            trainedMuscles += muscleGroup
                        }
                    }
                }
            }

        val underTrainedMuscles = PRIMARY_MUSCLE_GROUPS.filter { it !in trainedMuscles }

        return LastSessionDelta(
            workoutId = latestWorkout.id,
            workoutTitle = latestWorkout.name?.takeIf { it.isNotBlank() } ?: DEFAULT_WORKOUT_TITLE,
            prCount = prCount,
            topPrNames = prExerciseNames.distinct(),
            improvedCount = improvedCount,
            stalledLifts = stalledLifts,
            underTrainedMuscles = underTrainedMuscles
        )
    }

    internal fun exerciseKey(exercise: Exercise): String =
        exercise.exerciseTemplateId?.takeIf { it.isNotBlank() }
            ?: exercise.name.trim().lowercase()

    private fun isWorkingSet(set: Set): Boolean =
        set.reps == null ||
            set.reps > 0 ||
            (set.duration ?: 0) > 0 ||
            (set.distance ?: 0.0) > 0.0

    private const val DEFAULT_WORKOUT_TITLE = "Workout"
}
