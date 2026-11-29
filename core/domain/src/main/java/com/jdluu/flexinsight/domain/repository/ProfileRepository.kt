package com.jdluu.flexinsight.domain.repository

import com.jdluu.flexinsight.domain.model.ProfileInfo

/**
 * Read-only profile summary combining local stats with API key and remote workout status.
 */
interface ProfileRepository {
    suspend fun getProfileInfo(): ProfileInfo
}
