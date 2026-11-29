package com.jdluu.flexinsight.domain.sync

import kotlinx.coroutines.flow.Flow

/** What the last Hevy sync did, as far as the UI needs to know. */
interface SyncStatusRepository {
    /** Epoch millis of the last successful sync, or null before the first one. */
    val lastSyncAtFlow: Flow<Long?>

    /** Workouts the last sync added that the user has not been told about yet. */
    val pendingNewWorkoutsFlow: Flow<Int>

    /** Workouts the last sync removed that the user has not been told about yet. */
    val pendingDeletedWorkoutsFlow: Flow<Int>

    suspend fun clearPendingNewWorkouts()

    suspend fun clearPendingDeletedWorkouts()
}

/** Whether data synced at [lastSyncAt] is old enough to sync again before using it. */
fun isSyncStale(lastSyncAt: Long?, now: Long, maxAgeMillis: Long): Boolean =
    lastSyncAt == null || now - lastSyncAt > maxAgeMillis
