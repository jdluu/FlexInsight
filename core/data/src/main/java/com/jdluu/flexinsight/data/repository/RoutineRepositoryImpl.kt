package com.jdluu.flexinsight.data.repository

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.ErrorHandler
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.logger.AppLogger
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.data.api.CreatedRoutine
import com.jdluu.flexinsight.data.api.FlexApiClient
import com.jdluu.flexinsight.data.api.FlexApiService
import com.jdluu.flexinsight.data.api.HevyPageSize
import com.jdluu.flexinsight.data.cache.CacheKeys
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.cache.CacheTTL
import com.jdluu.flexinsight.data.mapper.RoutineMapper
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import com.jdluu.flexinsight.domain.model.CreateRoutineDraft
import com.jdluu.flexinsight.domain.model.Routine
import com.jdluu.flexinsight.domain.model.RoutineFolder
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.RoutineRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/**
 * Repository for routine-related operations.
 */
class RoutineRepositoryImpl(
    private val apiKeyManager: ApiKeyManager,
    private val networkMonitor: NetworkMonitor,
    private val apiClient: FlexApiClient,
    private val cacheManager: CacheManager,
    private val exerciseRepository: ExerciseRepository
) : RoutineRepository {
    private var apiService: FlexApiService? = null
    private var currentApiKey: String? = null

    private suspend fun getApiService(): Result<FlexApiService> {
        val apiKey = apiKeyManager.getApiKey() ?: return Result.error(
            ApiError.AuthError.InvalidApiKey
        )

        if (apiService == null || currentApiKey != apiKey) {
            apiService = apiClient.createApiService(apiKey)
            currentApiKey = apiKey
        }

        val service = apiService ?: return Result.error(ApiError.Unknown("API service not initialized"))
        return Result.success(service)
    }

    override fun invalidateApiService() {
        apiService = null
        currentApiKey = null
        cacheManager.invalidate(CacheKeys.ROUTINES)
    }

    override suspend fun syncRoutines(): Result<Unit> {
        val apiServiceResult = getApiService()
        if (apiServiceResult is Result.Error) {
            return Result.error(apiServiceResult.error)
        }

        if (!networkMonitor.hasNetworkConnection()) {
            return Result.error(ApiError.NetworkError.NoConnection)
        }

        val apiService = (apiServiceResult as Result.Success).data

        return try {
            var page = 1
            var hasMore = true
            val allRoutines = mutableListOf<Routine>()

            val exerciseTemplateMappingResult = exerciseRepository.getExerciseTemplateMapping()
            val exerciseTemplateMapping = if (exerciseTemplateMappingResult is Result.Success) {
                exerciseTemplateMappingResult.data
            } else {
                emptyMap()
            }

            while (hasMore && page <= MAX_PAGES) {
                val response = apiService.getRoutines(page, HevyPageSize.DEFAULT)

                if (response.isSuccessful) {
                    val paginatedResponse = response.body() ?: return Result.error(
                        ApiError.Unknown("Empty response body")
                    )
                    // List entries are complete routines (exercises and sets included), so
                    // there is no per-routine detail request.
                    val routines = paginatedResponse.routines
                    if (routines.isNullOrEmpty()) break
                    routines.forEach { routineResponse ->
                        allRoutines.add(RoutineMapper.toRoutine(routineResponse, exerciseTemplateMapping))
                    }

                    hasMore = paginatedResponse.pageCount > 0 && page < paginatedResponse.pageCount && page < MAX_PAGES
                    page++
                } else {
                    val error = ErrorHandler.handleHttpException(
                        retrofit2.HttpException(response)
                    )

                    if (error is ApiError.AuthError) {
                        invalidateApiService()
                    }

                    return Result.error(error)
                }
            }

            cacheManager.put(CacheKeys.ROUTINES, allRoutines)

            Result.success(Unit)
        } catch (e: Exception) {
            val error = ErrorHandler.handleError(e)
            Result.error(error)
        }
    }

    override fun getRoutines(): Flow<List<Routine>> {
        return flow {
            val cached = cacheManager.get<List<Routine>>(
                CacheKeys.ROUTINES,
                CacheTTL.ROUTINES
            )
            emit(cached ?: emptyList())
        }
    }

    override suspend fun getRoutineById(routineId: String): Result<Routine> {
        if (routineId.isBlank()) {
            return Result.error(ApiError.ClientError.BadRequest)
        }

        val routines = getRoutines().first()
        val routine = routines.firstOrNull { it.id == routineId }

        return if (routine != null) {
            Result.success(routine)
        } else {
            val apiServiceResult = getApiService()
            if (apiServiceResult is Result.Error) {
                return apiServiceResult
            }

            if (!networkMonitor.hasNetworkConnection()) {
                return Result.error(ApiError.NetworkError.NoConnection)
            }

            val apiService = (apiServiceResult as Result.Success).data

            try {
                val response = apiService.getRoutineById(routineId)

                if (response.isSuccessful) {
                    val routineResponse = response.body()?.routine ?: return Result.error(
                        ApiError.Unknown("Empty response body")
                    )

                    val exerciseTemplateMappingResult = exerciseRepository.getExerciseTemplateMapping()
                    val exerciseTemplateMapping = if (exerciseTemplateMappingResult is Result.Success) {
                        exerciseTemplateMappingResult.data
                    } else {
                        emptyMap()
                    }

                    val mappedRoutine = RoutineMapper.toRoutine(routineResponse, exerciseTemplateMapping)
                    Result.success(mappedRoutine)
                } else {
                    val error = ErrorHandler.handleHttpException(
                        retrofit2.HttpException(response)
                    )
                    Result.error(error)
                }
            } catch (e: Exception) {
                val error = ErrorHandler.handleError(e)
                Result.error(error)
            }
        }
    }

    override suspend fun getRoutineFolders(): Result<List<RoutineFolder>> {
        val cached = cacheManager.get<List<RoutineFolder>>(
            CacheKeys.ROUTINE_FOLDERS,
            CacheTTL.ROUTINE_FOLDERS
        )
        if (cached != null) {
            return Result.success(cached)
        }

        val apiServiceResult = getApiService()
        if (apiServiceResult is Result.Error) {
            return Result.error(apiServiceResult.error)
        }

        if (!networkMonitor.hasNetworkConnection()) {
            return Result.error(ApiError.NetworkError.NoConnection)
        }

        val apiService = (apiServiceResult as Result.Success).data

        return try {
            var page = 1
            var hasMore = true
            val allFolders = mutableListOf<RoutineFolder>()

            while (hasMore && page <= MAX_PAGES) {
                val response = apiService.getRoutineFolders(page, HevyPageSize.DEFAULT)

                if (response.isSuccessful) {
                    val paginatedResponse = response.body() ?: return Result.error(
                        ApiError.Unknown("Empty response body")
                    )

                    val folders = paginatedResponse.folders
                    if (folders.isNullOrEmpty()) break
                    allFolders.addAll(folders.map { RoutineMapper.toRoutineFolder(it) })
                    hasMore = paginatedResponse.pageCount > 0 && page < paginatedResponse.pageCount && page < MAX_PAGES
                    page++
                } else {
                    val error = ErrorHandler.handleHttpException(retrofit2.HttpException(response))
                    if (error is ApiError.AuthError) invalidateApiService()
                    return Result.error(error)
                }
            }

            cacheManager.put(CacheKeys.ROUTINE_FOLDERS, allFolders)
            Result.success(allFolders)
        } catch (e: Exception) {
            val error = ErrorHandler.handleError(e)
            Result.error(error)
        }
    }

    override suspend fun createRoutine(draft: CreateRoutineDraft): Result<String> {
        val validatedDraft = sanitizeAndValidateDraft(draft)
            ?: return Result.error(ApiError.ClientError.BadRequest)

        val apiServiceResult = getApiService()
        if (apiServiceResult is Result.Error) {
            return Result.error(apiServiceResult.error)
        }

        if (!networkMonitor.hasNetworkConnection()) {
            return Result.error(ApiError.NetworkError.NoConnection)
        }

        val service = (apiServiceResult as Result.Success).data

        return try {
            val request = RoutineMapper.toCreateRoutineRequest(validatedDraft)
            val response = service.createRoutine(request)

            if (response.isSuccessful) {
                // Hevy created the routine whatever the body looks like; never report it failed.
                val id = CreatedRoutine.idFrom(readLimitedBody(response.body())).orEmpty()
                AppLogger.d("Created routine ${id.ifEmpty { "(id not in response)" }}")
                cacheManager.invalidate(CacheKeys.ROUTINES)
                Result.success(id)
            } else {
                val error = ErrorHandler.handleHttpException(
                    retrofit2.HttpException(response)
                )
                if (error is ApiError.AuthError) {
                    invalidateApiService()
                }
                Result.error(error)
            }
        } catch (e: Exception) {
            val error = ErrorHandler.handleError(e)
            Result.error(error)
        }
    }

    private fun sanitizeAndValidateDraft(draft: CreateRoutineDraft): CreateRoutineDraft? {
        val title = draft.title.trim()
        if (title.isEmpty() || title.length > MAX_ROUTINE_TITLE_LENGTH) return null
        if (draft.exercises.isEmpty()) return null

        for (exercise in draft.exercises) {
            if (exercise.exerciseTemplateId.isBlank()) return null
            if (exercise.sets.isEmpty()) return null
            for (set in exercise.sets) {
                if (set.type !in ALLOWED_SET_TYPES) return null
                val weightKg = set.weightKg
                if (weightKg != null && (!weightKg.isFinite() || weightKg < 0.0)) return null
                val reps = set.reps
                if (reps != null && reps <= 0) return null
            }
        }
        return draft.copy(title = title)
    }

    private fun readLimitedBody(body: okhttp3.ResponseBody?): String? {
        if (body == null) return null
        return body.use { responseBody ->
            responseBody.byteStream().use { stream ->
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (total < MAX_CREATE_RESPONSE_BYTES) {
                    val toRead = minOf(buffer.size, MAX_CREATE_RESPONSE_BYTES - total)
                    val read = stream.read(buffer, 0, toRead)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                    total += read
                }
                out.toString(Charsets.UTF_8.name())
            }
        }
    }

    private companion object {
        const val MAX_PAGES = 200
        const val MAX_ROUTINE_TITLE_LENGTH = 120
        const val MAX_CREATE_RESPONSE_BYTES = 64 * 1024
        val ALLOWED_SET_TYPES = setOf("normal", "warmup", "dropset", "failure")
    }
}
