package com.jdluu.flexinsight.data.sync

import com.jdluu.flexinsight.data.preferences.SyncPreferencesManager
import com.jdluu.flexinsight.domain.health.HealthConnectDataSource
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncCoordinator @Inject constructor(
    private val workoutRepository: WorkoutQueryRepository,
    private val syncPreferencesManager: SyncPreferencesManager,
    private val healthConnectDataSource: HealthConnectDataSource
) : SyncCompleteListener {
    override suspend fun onSyncComplete() {
        val count = workoutRepository.getWorkoutCount().first()
        syncPreferencesManager.recordSyncSuccess(count)
        val recent = workoutRepository.getRecentWorkouts(limit = 5).first()
        healthConnectDataSource.writeWorkoutsToHealthConnect(recent)
    }
}
