package com.jdluu.flexinsight.data.cache

import com.jdluu.flexinsight.domain.cache.CacheCleaner
import javax.inject.Inject

/** Settings → Clear Cache: drops every in-memory cache, so the next screen reloads from Room and Hevy. */
class DefaultCacheCleaner @Inject constructor(
    private val cacheManager: CacheManager
) : CacheCleaner {
    override fun clearAll() {
        cacheManager.clear()
    }
}
