package com.jdluu.flexinsight.domain.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncStalenessTest {

    @Test
    fun `never synced is stale`() = assertTrue(isSyncStale(lastSyncAt = null, now = 1_000, maxAgeMillis = 600))

    @Test
    fun `a sync within the window is fresh, past it is stale`() {
        assertFalse(isSyncStale(lastSyncAt = 1_000, now = 1_600, maxAgeMillis = 600))
        assertTrue(isSyncStale(lastSyncAt = 1_000, now = 1_601, maxAgeMillis = 600))
    }
}
