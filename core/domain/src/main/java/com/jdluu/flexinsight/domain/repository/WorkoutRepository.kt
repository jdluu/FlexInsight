package com.jdluu.flexinsight.domain.repository

/**
 * Unified interface for workout-related operations, composing query and mutation contracts.
 */
interface WorkoutRepository : WorkoutQueryRepository, WorkoutMutationRepository {
    override fun invalidateApiService()
}
