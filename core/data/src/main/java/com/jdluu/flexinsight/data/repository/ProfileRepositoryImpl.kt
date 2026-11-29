package com.jdluu.flexinsight.data.repository

import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.model.ProfileInfo
import com.jdluu.flexinsight.domain.preferences.ApiKeyStatusSource
import com.jdluu.flexinsight.domain.repository.ProfileRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import javax.inject.Inject

class ProfileRepositoryImpl @Inject constructor(
    private val apiKeyManager: ApiKeyStatusSource,
    private val workoutQueryRepository: WorkoutQueryRepository,
    private val statsQueryRepository: StatsQueryRepository
) : ProfileRepository {

    override suspend fun getProfileInfo(): ProfileInfo {
        val hasApiKey = apiKeyManager.hasApiKey()
        val remoteCount = if (hasApiKey) {
            (workoutQueryRepository.getRemoteWorkoutCount() as? Result.Success)?.data
        } else {
            null
        }
        return statsQueryRepository.getProfileInfo(hasApiKey, remoteCount)
    }
}
