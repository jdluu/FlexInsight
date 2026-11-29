package com.jdluu.flexinsight.domain.preferences

import kotlinx.coroutines.flow.Flow

/** Whether a Hevy API key is stored, for callers that never need the key itself. */
interface ApiKeyStatusSource {
    suspend fun hasApiKey(): Boolean
}

/** The stored Hevy API key. Implementations keep it encrypted at rest. */
interface ApiKeyRepository : ApiKeyStatusSource {
    val apiKeyFlow: Flow<String?>

    suspend fun getApiKey(): String?

    suspend fun saveApiKey(apiKey: String)

    suspend fun clearApiKey()

    fun isValidApiKeyFormat(apiKey: String): Boolean
}
