package com.jdluu.flexinsight.domain.repository

import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.Set
import com.jdluu.flexinsight.domain.model.Workout

/**
 * Mutation concerns for workouts: persisting synced workouts and pulling them from Hevy.
 * Reads/queries live in [WorkoutQueryRepository].
 */
interface WorkoutMutationRepository {
    fun invalidateApiService()

    suspend fun saveWorkout(workout: Workout, exercises: List<Exercise>, sets: List<Set>)

    suspend fun syncWorkouts(): Result<Unit>
}
