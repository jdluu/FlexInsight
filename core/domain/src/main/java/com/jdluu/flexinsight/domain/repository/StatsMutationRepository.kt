package com.jdluu.flexinsight.domain.repository

/**
 * Mutation concerns for statistics: derived data rebuilt after a sync.
 */
interface StatsMutationRepository {
    fun invalidateStatsCache()

    /** Re-derives which sets are personal records from all synced workouts. */
    suspend fun recomputePersonalRecords()
}
