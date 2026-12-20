package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.domain.calc.LastSessionDeltaCalculator
import com.jdluu.flexinsight.domain.calc.LoggedSet
import com.jdluu.flexinsight.domain.calc.PersonalRecordCalculator
import com.jdluu.flexinsight.domain.model.LastSessionDelta
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.model.Workout
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Computes [LastSessionDelta] for the latest non-deleted workout using persisted workout history
 * and resolved exercise muscle groups.
 */
class GetLastSessionDeltaUseCase @Inject constructor(
    private val workoutQueryRepository: WorkoutQueryRepository,
    private val exerciseRepository: ExerciseRepository
) {
    suspend operator fun invoke(nowMillis: Long = System.currentTimeMillis()): LastSessionDelta? {
        val activeWorkouts = workoutQueryRepository.getWorkouts().first()
            .filter { !it.isDeleted }
            .sortedWith(compareByDescending<Workout> { it.startTime }.thenByDescending { it.id })
        val latestWorkout = activeWorkouts.firstOrNull() ?: return null

        val allExercises = workoutQueryRepository.getExercisesByWorkoutIds(activeWorkouts.map { it.id })
        val latestExercises = allExercises.filter { it.workoutId == latestWorkout.id }
        val latestKeys = latestExercises.map { LastSessionDeltaCalculator.exerciseKey(it) }.toSet()

        val windowStart = nowMillis - LastSessionDeltaCalculator.SEVEN_DAYS_MS
        val recentWorkoutIds = activeWorkouts
            .asSequence()
            .filter { it.startTime in windowStart..nowMillis }
            .map { it.id }
            .toSet()

        val relevantExercises = allExercises.filter { ex ->
            ex.workoutId == latestWorkout.id ||
                ex.workoutId in recentWorkoutIds ||
                LastSessionDeltaCalculator.exerciseKey(ex) in latestKeys
        }
        val relevantSets = workoutQueryRepository.getSetsByExerciseIds(relevantExercises.map { it.id })

        val workoutStartById = activeWorkouts.associate { it.id to it.startTime }
        val exerciseById = relevantExercises.associateBy { it.id }

        val loggedSetsForLatestLifts = relevantSets.mapNotNull { set ->
            val ex = exerciseById[set.exerciseId] ?: return@mapNotNull null
            val key = LastSessionDeltaCalculator.exerciseKey(ex)
            if (key !in latestKeys) return@mapNotNull null
            val startMillis = workoutStartById[ex.workoutId] ?: return@mapNotNull null
            LoggedSet(
                setId = set.id,
                exerciseKey = key,
                workoutId = ex.workoutId,
                workoutStartMillis = startMillis,
                setNumber = set.number,
                weightKg = set.weight,
                reps = set.reps
            )
        }

        val personalRecordSetIds = buildSet {
            addAll(PersonalRecordCalculator.recordSetIds(loggedSetsForLatestLifts))
            relevantSets.forEach { set ->
                if (set.isPersonalRecord) add(set.id)
            }
        }

        val muscleGroupCache = mutableMapOf<String, MuscleGroup?>()
        val exerciseMuscleGroups = buildMap {
            relevantExercises
                .filter { it.workoutId in recentWorkoutIds }
                .forEach { ex ->
                    val cacheKey = LastSessionDeltaCalculator.exerciseKey(ex)
                    val resolved = muscleGroupCache.getOrPut(cacheKey) {
                        val rawGroup = runCatching {
                            exerciseRepository.getMuscleGroupForExercise(ex)
                        }.getOrNull()
                        MuscleGroup.fromString(rawGroup)
                    }
                    if (resolved != null) {
                        put(ex.id, resolved)
                    }
                }
        }

        return LastSessionDeltaCalculator.compute(
            workouts = activeWorkouts,
            exercises = relevantExercises,
            sets = relevantSets,
            personalRecordSetIds = personalRecordSetIds,
            exerciseMuscleGroups = exerciseMuscleGroups,
            nowMillis = nowMillis
        )
    }
}
