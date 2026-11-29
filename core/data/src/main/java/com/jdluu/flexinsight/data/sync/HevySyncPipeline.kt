package com.jdluu.flexinsight.data.sync

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.RoutineRepository
import com.jdluu.flexinsight.domain.repository.StatsMutationRepository
import com.jdluu.flexinsight.domain.repository.WorkoutMutationRepository
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import javax.inject.Inject

/**
 * Orchestrates full remote-to-local Hevy sync across templates, workouts, and routines
 * and invalidates derived stats caches upon completion.
 */
class HevySyncPipeline @Inject constructor(
    private val exerciseRepository: ExerciseRepository,
    private val workoutMutationRepository: WorkoutMutationRepository,
    private val routineRepository: RoutineRepository,
    private val statsMutationRepository: StatsMutationRepository
) : HevySyncSource {

    override suspend fun syncAll(): Result<Unit> {
        val errors = mutableListOf<ApiError>()

        when (val templates = exerciseRepository.getExerciseTemplateMapping()) {
            is Result.Error -> errors.add(templates.error)
            is Result.Success -> Unit
        }
        when (val workouts = workoutMutationRepository.syncWorkouts()) {
            is Result.Error -> errors.add(workouts.error)
            is Result.Success -> Unit
        }
        when (val routines = routineRepository.syncRoutines()) {
            is Result.Error -> errors.add(routines.error)
            is Result.Success -> Unit
        }

        // Hevy does not mark record sets, so they are derived from whatever workouts are stored.
        statsMutationRepository.recomputePersonalRecords()
        // Steps are independent: workouts saved by a successful step must not be hidden behind
        // stale cached stats because a later step failed.
        statsMutationRepository.invalidateStatsCache()
        return mergeSyncErrors(errors) ?: Result.Success(Unit)
    }

    companion object {
        internal fun mergeSyncErrors(errors: List<ApiError>): Result<Unit>? {
            if (errors.isEmpty()) return null
            val message = errors.joinToString("; ") { it.message }
            return Result.Error(
                ApiError.Unknown(
                    if (errors.size == 1) errors.first().message else "Sync failed: $message"
                )
            )
        }
    }
}
