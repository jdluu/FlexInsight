package com.jdluu.flexinsight.data.repository

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.ErrorHandler
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.data.api.FlexApiClient
import com.jdluu.flexinsight.data.api.FlexApiService
import com.jdluu.flexinsight.data.api.HevyPageSize
import com.jdluu.flexinsight.data.cache.CacheKeys
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.cache.CacheTTL
import com.jdluu.flexinsight.data.local.dao.ExerciseDao
import com.jdluu.flexinsight.data.mapper.EntityMapper
import com.jdluu.flexinsight.data.mapper.ExerciseMapper
import com.jdluu.flexinsight.data.model.ExerciseTemplateResponse
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.ExerciseHistory
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Repository for exercise-related operations.
 * Handles exercise templates and muscle group mapping.
 */
class ExerciseRepositoryImpl(
    private val exerciseDao: ExerciseDao,
    private val apiKeyManager: ApiKeyManager,
    private val networkMonitor: NetworkMonitor,
    private val apiClient: FlexApiClient,
    private val cacheManager: CacheManager
) : ExerciseRepository {
    private var apiService: FlexApiService? = null
    private var currentApiKey: String? = null
    private val templateLoad = Mutex()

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
        cacheManager.invalidate(CacheKeys.EXERCISE_TEMPLATES)
        cacheManager.invalidate(CacheKeys.EXERCISE_TEMPLATE_NAMES)
    }

    override suspend fun getExerciseTemplateNameMapping(): Result<Map<String, String>> {
        val fromEvents = cacheManager.get<Map<String, String>>(
            CacheKeys.EXERCISE_TEMPLATES_FROM_EVENTS,
            CacheTTL.EXERCISE_TEMPLATES_FROM_EVENTS
        ) ?: emptyMap()

        return when (val templates = loadTemplates()) {
            is Result.Success -> Result.success(fromEvents + templates.data.names)
            is Result.Error -> if (fromEvents.isNotEmpty()) Result.success(fromEvents) else templates
        }
    }

    override suspend fun getExerciseTemplateMapping(): Result<Map<String, String>> {
        val eventsCached = cacheManager.get<Map<String, String>>(
            CacheKeys.EXERCISE_TEMPLATES_FROM_EVENTS,
            CacheTTL.EXERCISE_TEMPLATES_FROM_EVENTS
        )

        return when (val templates = loadTemplates()) {
            is Result.Success -> Result.success(templates.data.muscleGroups)
            is Result.Error -> if (eventsCached != null) Result.success(emptyMap()) else templates
        }
    }

    /** Template id to title, and template id to primary muscle group, from one download. */
    private class TemplateMaps(val names: Map<String, String>, val muscleGroups: Map<String, String>)

    /**
     * Returns both template maps, downloading every template page at most once per cache
     * lifetime. Callers that arrive while a download is running wait for it instead of starting
     * their own; the dashboard and the sync both ask at launch.
     */
    private suspend fun loadTemplates(): Result<TemplateMaps> = templateLoad.withLock {
        cachedTemplates()?.let { return@withLock Result.success(it) }

        if (!networkMonitor.hasNetworkConnection()) {
            return@withLock Result.error(ApiError.NetworkError.NoConnection)
        }

        when (val fetched = fetchAllTemplatesFromApi()) {
            is Result.Error -> fetched
            is Result.Success -> {
                val names = fetched.data.associate { it.id to it.title }
                val muscleGroups = fetched.data.mapNotNull { response ->
                    val template = ExerciseMapper.toExerciseTemplate(response)
                    template.muscleGroup?.let { template.id to it }
                }.toMap()
                cacheManager.put(CacheKeys.EXERCISE_TEMPLATE_NAMES, names)
                cacheManager.put(CacheKeys.EXERCISE_TEMPLATES, muscleGroups)
                Result.success(TemplateMaps(names, muscleGroups))
            }
        }
    }

    private fun cachedTemplates(): TemplateMaps? {
        val names = cacheManager.get<Map<String, String>>(
            CacheKeys.EXERCISE_TEMPLATE_NAMES,
            CacheTTL.EXERCISE_TEMPLATE_NAMES
        ) ?: return null
        val muscleGroups = cacheManager.get<Map<String, String>>(
            CacheKeys.EXERCISE_TEMPLATES,
            CacheTTL.EXERCISE_TEMPLATES
        ) ?: return null
        return TemplateMaps(names, muscleGroups)
    }

    private suspend fun fetchAllTemplatesFromApi(): Result<List<ExerciseTemplateResponse>> {
        val apiServiceResult = getApiService()
        if (apiServiceResult is Result.Error) {
            return apiServiceResult
        }

        val apiService = (apiServiceResult as Result.Success).data

        return try {
            var page = 1
            var hasMore = true
            val allTemplates = mutableListOf<ExerciseTemplateResponse>()

            while (hasMore && page <= MAX_PAGES) {
                val response = apiService.getExerciseTemplates(page, HevyPageSize.EXERCISE_TEMPLATES)
                if (!response.isSuccessful) {
                    val error = ErrorHandler.handleHttpException(retrofit2.HttpException(response))
                    return Result.error(error)
                }

                val paginatedResponse = response.body()
                    ?: return Result.error(ApiError.Unknown("Empty response body"))
                val templates = paginatedResponse.exerciseTemplates
                if (templates.isNullOrEmpty()) break
                allTemplates.addAll(templates)
                hasMore = paginatedResponse.pageCount > 0 && page < paginatedResponse.pageCount && page < MAX_PAGES
                page++
            }

            Result.success(allTemplates)
        } catch (e: Exception) {
            Result.error(ErrorHandler.handleError(e))
        }
    }

    override suspend fun getMuscleGroupForExercise(exercise: Exercise): String? {
        if (exercise.exerciseTemplateId != null) {
            val templateMappingResult = getExerciseTemplateMapping()
            if (templateMappingResult is Result.Success) {
                templateMappingResult.data[exercise.exerciseTemplateId]?.let { return it }
            }
        }
        return getMuscleGroupFromExerciseName(exercise.name)
    }

    private fun getMuscleGroupFromExerciseName(exerciseName: String): String? {
        val name = exerciseName.lowercase()

        if (name.contains("bench") || name.contains("chest") || name.contains("pec") ||
            name.contains("fly") || (name.contains("press") && (name.contains("incline") || name.contains("decline")))) {
            return "Chest"
        }

        if (name.contains("row") || name.contains("pull") || name.contains("lat") ||
            name.contains("deadlift") || name.contains("shrug") || name.contains("rear delt")) {
            return "Back"
        }

        if (name.contains("squat") || name.contains("leg") || name.contains("quad") ||
            name.contains("hamstring") || name.contains("calf") || name.contains("lunge") ||
            name.contains("glute") || name.contains("hip")) {
            return "Legs"
        }

        if (name.contains("shoulder") || name.contains("delt") ||
            (name.contains("press") && (name.contains("overhead") || name.contains("military"))) ||
            name.contains("lateral raise") || name.contains("front raise")) {
            return "Shoulders"
        }

        if (name.contains("bicep") || name.contains("tricep") || name.contains("curl") ||
            name.contains("pushdown") || name.contains("dip") || name.contains("preacher")) {
            return "Arms"
        }

        if (name.contains("ab") || name.contains("core") || name.contains("crunch") ||
            name.contains("plank") || name.contains("sit-up") || name.contains("oblique")) {
            return "Core"
        }

        if (name.contains("run") || name.contains("bike") || name.contains("cardio") ||
            name.contains("walk") || name.contains("elliptical") || name.contains("stair")) {
            return "Cardio"
        }

        return null
    }

    override fun getExercisesByWorkoutId(workoutId: String): Flow<List<Exercise>> {
        return exerciseDao.getExercisesByWorkoutIdFlow(workoutId).map { list ->
            list.map(EntityMapper::toDomain)
        }
    }

    override fun getAllExercises(): Flow<List<Exercise>> {
        return exerciseDao.getAllExercises().map { list ->
            list.map(EntityMapper::toDomain)
        }
    }

    override suspend fun getExercisesByWorkoutIdSuspend(workoutId: String): List<Exercise> {
        return exerciseDao.getExercisesByWorkoutId(workoutId).map(EntityMapper::toDomain)
    }

    override suspend fun getExerciseById(exerciseId: String): Exercise? {
        return exerciseDao.getExerciseById(exerciseId)?.let(EntityMapper::toDomain)
    }

    override suspend fun getExerciseHistory(templateId: String): Result<ExerciseHistory> {
        if (templateId.isBlank()) {
            return Result.error(ApiError.ClientError.BadRequest)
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
            val response = apiService.getExerciseHistory(templateId)

            if (response.isSuccessful) {
                val historyResponse = response.body() ?: return Result.error(
                    ApiError.Unknown("Empty response body")
                )
                Result.success(ExerciseMapper.toExerciseHistory(templateId, historyResponse))
            } else {
                val error = ErrorHandler.handleHttpException(retrofit2.HttpException(response))
                Result.error(error)
            }
        } catch (e: Exception) {
            val error = ErrorHandler.handleError(e)
            Result.error(error)
        }
    }

    private companion object {
        const val MAX_PAGES = 200
    }
}
