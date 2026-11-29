package com.jdluu.flexinsight.domain.calc

import com.jdluu.flexinsight.domain.model.PRDetails
import com.jdluu.flexinsight.domain.model.Set

/** One logged set, as personal-record detection needs it. */
data class LoggedSet(
    val setId: String,
    /** Identifies the exercise across workouts: its Hevy template id, else its name. */
    val exerciseKey: String,
    val workoutId: String,
    val workoutStartMillis: Long,
    val setNumber: Int,
    val weightKg: Double?,
    val reps: Int?
)

/**
 * Pure personal-record math: best-set tonnage and PR-flag detection.
 */
object PersonalRecordCalculator {

    /**
     * The sets that set a new heaviest weight for their exercise. Hevy's API does not say which
     * sets were records, so they are derived from the history: workout by workout, oldest first,
     * the heaviest set of a workout is a record when it beats every earlier workout for that
     * exercise. An exercise's first workout only sets the baseline. Sets without a positive
     * weight and at least one rep never count. Within a workout the first set at the top weight
     * is the record.
     */
    fun recordSetIds(sets: List<LoggedSet>): kotlin.collections.Set<String> {
        val records = mutableSetOf<String>()
        sets.asSequence()
            .filter { (it.weightKg ?: 0.0) > 0.0 && (it.reps ?: 0) > 0 }
            .groupBy { it.exerciseKey }
            .values
            .forEach { perExercise ->
                var best: Double? = null
                perExercise
                    .groupBy { it.workoutId }
                    .values
                    .sortedBy { it.first().workoutStartMillis }
                    .forEach { workoutSets ->
                        val top = workoutSets.sortedBy { it.setNumber }.maxBy { it.weightKg!! }
                        val previous = best
                        if (previous != null && top.weightKg!! > previous) records += top.setId
                        if (previous == null || top.weightKg!! > previous) best = top.weightKg
                    }
            }
        return records
    }

    /** Heaviest single set by tonnage; empty input yields 0.0. */
    fun bestSetVolume(sets: List<Set>): Double =
        sets.maxOfOrNull { VolumeCalculator.setVolume(it.weight, it.reps) } ?: 0.0

    /** True when any set carries the personal-record flag. */
    fun hasPersonalRecord(sets: List<Set>): Boolean = sets.any { it.isPersonalRecord }

    /**
     * The set ids of each exercise's most recent record: the ones the UI badges as new.
     * Ties on date keep the first record in [records].
     */
    fun newestRecordSetIds(records: List<PRDetails>): kotlin.collections.Set<String> =
        records.groupBy { it.exerciseName }
            .values
            .mapNotNull { perExercise -> perExercise.maxByOrNull { it.date }?.setId }
            .toSet()
}
