package com.jdluu.flexinsight.data.cache

import com.jdluu.flexinsight.domain.repository.StatsMutationRepository
import javax.inject.Inject

/**
 * Narrow cache invalidation contract for settings and cache management without
 * exposing internal cache keys or a monolithic repository.
 */
interface CacheCleaner {
    fun clearAll()
}

class DefaultCacheCleaner @Inject constructor(
    private val cacheManager: CacheManager,
    private val statsMutationRepository: StatsMutationRepository
) : CacheCleaner {
    override fun clearAll() {
        cacheManager.invalidate(CacheKeys.EXERCISE_TEMPLATES)
        cacheManager.invalidate(CacheKeys.EXERCISE_TEMPLATE_NAMES)
        cacheManager.invalidate(CacheKeys.ROUTINES)
        statsMutationRepository.invalidateStatsCache()
    }
}
