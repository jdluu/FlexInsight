package com.jdluu.flexinsight.data.repository

import com.jdluu.flexinsight.domain.model.ProfileInfo
import com.jdluu.flexinsight.domain.preferences.ApiKeyStatusSource
import com.jdluu.flexinsight.domain.repository.ProfileRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import javax.inject.Inject

class ProfileRepositoryImpl @Inject constructor(
    private val apiKeyManager: ApiKeyStatusSource,
    private val statsQueryRepository: StatsQueryRepository
) : ProfileRepository {

    override suspend fun getProfileInfo(): ProfileInfo =
        statsQueryRepository.getProfileInfo(hasApiKey = apiKeyManager.hasApiKey())
}
