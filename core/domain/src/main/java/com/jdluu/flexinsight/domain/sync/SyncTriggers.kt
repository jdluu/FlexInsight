package com.jdluu.flexinsight.domain.sync

/** Starts Hevy syncs outside the foreground: once now, or on a recurring schedule. */
interface SyncScheduler {
    /** Queues one sync as soon as the phone is online (pull to refresh, AI Trainer pre-chat). */
    fun syncNow()

    /** Keeps a recurring background sync queued; calling it again changes nothing. */
    fun schedulePeriodicSync()
}

/** Notified when a full Hevy sync finishes, to run post-sync follow-ups. */
interface SyncCompleteListener {
    suspend fun onSyncComplete()
}
