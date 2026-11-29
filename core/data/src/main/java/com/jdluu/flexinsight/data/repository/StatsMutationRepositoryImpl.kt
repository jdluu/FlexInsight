package com.jdluu.flexinsight.data.repository

import androidx.room.withTransaction
import com.jdluu.flexinsight.data.cache.CacheKeys
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.local.FlexDatabase
import com.jdluu.flexinsight.domain.calc.LoggedSet
import com.jdluu.flexinsight.domain.calc.PersonalRecordCalculator
import com.jdluu.flexinsight.domain.repository.StatsMutationRepository

/**
 * Mutation implementation for statistics: rebuilds derived data and invalidates cached stats.
 */
class StatsMutationRepositoryImpl(
    private val database: FlexDatabase,
    private val cacheManager: CacheManager
) : StatsMutationRepository {

    override fun invalidateStatsCache() {
        cacheManager.invalidatePrefix(CacheKeys.WORKOUT_STATS)
        cacheManager.invalidatePrefix(CacheKeys.PRS_WITH_DETAILS)
        cacheManager.invalidatePrefix(CacheKeys.MUSCLE_GROUP_PROGRESS)
        cacheManager.invalidatePrefix(CacheKeys.WEEKLY_PROGRESS)
        cacheManager.invalidatePrefix(CacheKeys.VOLUME_TREND)
        cacheManager.invalidatePrefix(CacheKeys.DURATION_TREND)
    }

    override suspend fun recomputePersonalRecords() {
        val setDao = database.setDao()
        database.withTransaction {
            val records = PersonalRecordCalculator.recordSetIds(
                setDao.getLoggedSets().map {
                    LoggedSet(
                        setId = it.setId,
                        exerciseKey = it.exerciseKey,
                        workoutId = it.workoutId,
                        workoutStartMillis = it.workoutStartMillis,
                        setNumber = it.setNumber,
                        weightKg = it.weightKg,
                        reps = it.reps
                    )
                }
            )
            setDao.clearPersonalRecords()
            records.chunked(MAX_IDS_PER_STATEMENT).forEach { setDao.markPersonalRecords(it) }
        }
    }

    private companion object {
        const val MAX_IDS_PER_STATEMENT = 900
    }
}
