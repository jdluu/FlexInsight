package com.jdluu.flexinsight.data.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CacheManagerTest {

    private val cache = CacheManager()

    @Test
    fun `entries expire after their ttl`() {
        cache.put("k", 1)

        assertEquals(1, cache.get<Int>("k", ttlMillis = 60_000))
        assertNull(cache.get<Int>("k", ttlMillis = -1))
    }

    @Test
    fun `prefix invalidation drops every parameterised stats key`() {
        cache.put("${CacheKeys.WEEKLY_PROGRESS}4", "four")
        cache.put("${CacheKeys.WEEKLY_PROGRESS}12", "twelve")
        cache.put(CacheKeys.ROUTINES, "kept")

        cache.invalidatePrefix(CacheKeys.WEEKLY_PROGRESS)

        assertNull(cache.get<String>("${CacheKeys.WEEKLY_PROGRESS}4", 60_000))
        assertNull(cache.get<String>("${CacheKeys.WEEKLY_PROGRESS}12", 60_000))
        assertEquals("kept", cache.get<String>(CacheKeys.ROUTINES, 60_000))
    }

    @Test
    fun `clear cache in settings drops folders and event-learned names too`() {
        cache.put(CacheKeys.ROUTINE_FOLDERS, listOf("Push"))
        cache.put(CacheKeys.EXERCISE_TEMPLATES_FROM_EVENTS, mapOf("t1" to "Squat"))

        DefaultCacheCleaner(cache).clearAll()

        assertNull(cache.get<List<String>>(CacheKeys.ROUTINE_FOLDERS, 60_000))
        assertNull(cache.get<Map<String, String>>(CacheKeys.EXERCISE_TEMPLATES_FROM_EVENTS, 60_000))
    }
}
