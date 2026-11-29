package com.jdluu.flexinsight.domain.cache

/** Drops every in-memory cache, without exposing cache keys or repositories. */
interface CacheCleaner {
    fun clearAll()
}
