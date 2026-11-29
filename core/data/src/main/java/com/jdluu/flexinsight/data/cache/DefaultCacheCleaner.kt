package com.jdluu.flexinsight.data.cache

import com.jdluu.flexinsight.domain.cache.CacheCleaner
import com.jdluu.flexinsight.domain.repository.StatsMutationRepository
import javax.inject.Inject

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
