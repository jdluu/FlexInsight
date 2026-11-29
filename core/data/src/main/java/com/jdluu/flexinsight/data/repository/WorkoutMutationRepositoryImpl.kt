package com.jdluu.flexinsight.data.repository

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.ErrorHandler
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.logger.AppLogger
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.data.api.FlexApiClient
import com.jdluu.flexinsight.data.api.FlexApiService
import com.jdluu.flexinsight.data.api.HevyPageSize
import com.jdluu.flexinsight.data.cache.CacheKeys
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.cache.CacheTTL
import com.jdluu.flexinsight.data.local.dao.ExerciseDao
import com.jdluu.flexinsight.data.local.dao.SetDao
import com.jdluu.flexinsight.data.local.dao.WorkoutDao
import com.jdluu.flexinsight.data.mapper.EntityMapper
import com.jdluu.flexinsight.data.mapper.WorkoutMapper
import com.jdluu.flexinsight.data.model.WorkoutResponse
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import com.jdluu.flexinsight.data.preferences.SyncPreferencesManager
import com.jdluu.flexinsight.data.sync.SyncManager
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.Set
import com.jdluu.flexinsight.domain.model.Workout
import com.jdluu.flexinsight.domain.repository.WorkoutMutationRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Mutation/sync implementation for workouts.
 */
class WorkoutMutationRepositoryImpl(
    private val workoutDao: WorkoutDao,
    private val exerciseDao: ExerciseDao,
    private val setDao: SetDao,
    private val apiKeyManager: ApiKeyManager,
    private val networkMonitor: NetworkMonitor,
    private val apiClient: FlexApiClient,
    private val cacheManager: CacheManager,
    private val syncManager: SyncManager,
    private val syncPreferencesManager: SyncPreferencesManager
) : WorkoutMutationRepository {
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
    }

    override suspend fun saveWorkout(workout: Workout, exercises: List<Exercise>, sets: List<Set>) {
        workoutDao.insertWorkoutWithDetails(
            workout = EntityMapper.toEntity(workout),
            exercises = exercises.map(EntityMapper::toEntity),
            sets = sets.map(EntityMapper::toEntity),
            exerciseDao = exerciseDao,
            setDao = setDao
        )
    }

    private suspend fun saveWorkoutWithExercisesAndSets(workoutResponse: WorkoutResponse) {
        val workout = WorkoutMapper.toWorkout(workoutResponse)
        val exercises = mutableListOf<Exercise>()
        val sets = mutableListOf<Set>()

        workoutResponse.exercises?.forEach { exerciseResponse ->
            val exercise = WorkoutMapper.toExercise(exerciseResponse, workoutResponse.id)
            exercises.add(exercise)

            exerciseResponse.sets?.forEach { setResponse ->
                sets.add(WorkoutMapper.toSet(setResponse, exercise.id))
            }
        }

        saveWorkout(workout, exercises, sets)
    }

    override suspend fun syncWorkouts(): Result<Unit> {
        val apiServiceResult = getApiService()
        if (apiServiceResult is Result.Error) {
            return Result.error(apiServiceResult.error)
        }

        if (!networkMonitor.hasNetworkConnection()) {
            return Result.error(ApiError.NetworkError.NoConnection)
        }

        val mostRecentSynced = workoutDao.getMostRecentSyncedTimestamp()
        val localCount = workoutDao.getWorkoutCount()

        var shouldForceFullSync = false
        try {
            val remoteCountResult = fetchRemoteWorkoutCount()
            if (remoteCountResult is Result.Success) {
                val remoteCount = remoteCountResult.data
                if (localCount < remoteCount) {
                    shouldForceFullSync = true
                    AppLogger.d("Force full sync: Local $localCount < Remote $remoteCount")
                }
            }
        } catch (e: Exception) {
            AppLogger.e("Failed to check remote count during sync: ${e.message}")
        }

        val isIncrementalSync = mostRecentSynced != null && !shouldForceFullSync

        if (isIncrementalSync) {
            val eventsResult = syncWorkoutsFromEvents()
            if (eventsResult is Result.Success) {
                return eventsResult
            }
        }

        val apiService = (apiServiceResult as Result.Success).data

        // The list endpoint returns complete workouts (exercises and sets included), so each
        // page is saved as-is. Fetching workouts/{id} per item turned a 35-request sync into
        // ~375 requests.
        return try {
            var page = 1
            var hasMore = true

            while (hasMore) {
                val response = apiService.getWorkouts(page, HevyPageSize.DEFAULT)

                if (!response.isSuccessful) {
                    return Result.error(httpError(response))
                }

                val paginatedResponse = response.body() ?: return Result.error(
                    ApiError.Unknown("Empty response body")
                )
                val workoutsList = paginatedResponse.workouts.orEmpty()
                if (workoutsList.isEmpty()) break

                workoutsList.forEach { persistWorkout(it) }

                hasMore = page < paginatedResponse.pageCount
                page++
            }

            Result.success(Unit)
        } catch (e: Exception) {
            val error = ErrorHandler.handleError(e)
            Result.error(error)
        }
    }

    private fun timestampToIso8601(timestampMillis: Long): String {
        return ISO_UTC_FORMATTER.format(java.time.Instant.ofEpochMilli(timestampMillis))
    }

    private suspend fun syncWorkoutsFromEvents(): Result<Unit> {
        val apiServiceResult = getApiService()
        if (apiServiceResult is Result.Error) {
            return Result.error(apiServiceResult.error)
        }

        if (!networkMonitor.hasNetworkConnection()) {
            return Result.error(ApiError.NetworkError.NoConnection)
        }

        val apiService = (apiServiceResult as Result.Success).data

        return try {
            val mostRecentSynced = workoutDao.getMostRecentSyncedTimestamp()
            val sinceParam = mostRecentSynced?.let { timestampToIso8601(it) }
                ?: return Result.error(ApiError.Unknown("No previous sync timestamp, use regular sync"))

            var page = 1
            var hasMore = true

            while (hasMore) {
                val response = apiService.getWorkoutEvents(
                    page = page,
                    pageSize = HevyPageSize.DEFAULT,
                    since = sinceParam
                )

                if (!response.isSuccessful) {
                    return Result.error(httpError(response))
                }

                val eventsResponse = response.body() ?: return Result.error(
                    ApiError.Unknown("Empty response body")
                )
                val events = eventsResponse.events.orEmpty()
                if (events.isEmpty()) break

                val idsWithoutBody = mutableListOf<String>()
                events.forEach { event ->
                    when (event.type) {
                        // Hevy sends "updated" for both new and edited workouts, with the full
                        // workout attached and no top-level workout id.
                        EVENT_UPDATED, EVENT_CREATED -> {
                            val workout = event.workout
                            if (workout != null) {
                                persistWorkout(workout)
                            } else {
                                event.targetWorkoutId()?.let(idsWithoutBody::add)
                            }
                        }
                        EVENT_DELETED -> {
                            val workoutId = event.targetWorkoutId() ?: return@forEach
                            workoutDao.softDeleteWorkoutById(workoutId)
                            syncPreferencesManager.recordDeletedWorkout()
                        }
                        else -> AppLogger.w("Ignoring unknown workout event type ${event.type}", tag = TAG)
                    }
                }
                fetchAndSaveWorkoutDetails(apiService, idsWithoutBody.distinct())

                hasMore = page < eventsResponse.pageCount
                page++
            }

            Result.success(Unit)
        } catch (e: Exception) {
            val error = ErrorHandler.handleError(e)
            Result.error(error)
        }
    }

    private suspend fun persistWorkout(workout: WorkoutResponse) {
        saveWorkoutWithExercisesAndSets(workout)
        cacheExerciseTemplatesFromWorkout(workout)
    }

    private fun httpError(response: retrofit2.Response<*>): ApiError {
        val error = if (response.code() == 401 || response.code() == 403) {
            ApiError.AuthError.InvalidApiKey
        } else {
            ErrorHandler.handleHttpException(retrofit2.HttpException(response))
        }
        if (error is ApiError.AuthError) {
            invalidateApiService()
        }
        return error
    }

    override suspend fun updateWorkoutStatus(workoutId: String, isCompleted: Boolean, endTime: Long?): Result<Unit> {
        val workout = workoutDao.getWorkoutById(workoutId) ?: return Result.error(ApiError.Unknown("Workout not found"))

        val updatedWorkout = workout.copy(
            endTime = if (isCompleted) (endTime ?: System.currentTimeMillis()) else null,
            needsSync = true
        )

        workoutDao.updateWorkout(updatedWorkout)
        syncManager.syncNow()

        return Result.success(Unit)
    }

    override suspend fun rescheduleWorkout(workoutId: String, newStartTime: Long): Result<Unit> {
        val workout = workoutDao.getWorkoutById(workoutId) ?: return Result.error(ApiError.Unknown("Workout not found"))

        val updatedWorkout = workout.copy(
            startTime = newStartTime,
            needsSync = true
        )

        workoutDao.updateWorkout(updatedWorkout)
        syncManager.syncNow()

        return Result.success(Unit)
    }

    private suspend fun fetchAndSaveWorkoutDetails(
        apiService: FlexApiService,
        workoutIds: List<String>
    ) {
        if (workoutIds.isEmpty()) return

        coroutineScope {
            val semaphore = Semaphore(SYNC_DETAIL_CONCURRENCY)
            workoutIds.map { workoutId ->
                async {
                    semaphore.withPermit {
                        try {
                            val detailResponse = apiService.getWorkoutById(workoutId)
                            if (detailResponse.isSuccessful) {
                                val fullWorkout = detailResponse.body()
                                if (fullWorkout != null) {
                                    persistWorkout(fullWorkout)
                                }
                            } else {
                                AppLogger.e("Failed to fetch details for workout $workoutId")
                            }
                        } catch (e: Exception) {
                            AppLogger.e("Exception fetching details for workout $workoutId: ${e.message}")
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun fetchRemoteWorkoutCount(): Result<Int> {
        val apiServiceResult = getApiService()
        if (apiServiceResult is Result.Error) {
            return Result.error(apiServiceResult.error)
        }

        val apiService = (apiServiceResult as Result.Success).data

        return try {
            if (!networkMonitor.hasNetworkConnection()) {
                return Result.error(ApiError.NetworkError.NoConnection)
            }

            val response = apiService.getWorkoutCount()
            if (response.isSuccessful) {
                val countResponse = response.body()
                if (countResponse != null) {
                    Result.success(countResponse.workoutCount)
                } else {
                    Result.error(ApiError.Unknown("Empty response body"))
                }
            } else {
                val error = ErrorHandler.handleHttpException(retrofit2.HttpException(response))
                Result.error(error)
            }
        } catch (e: Exception) {
            val error = ErrorHandler.handleError(e)
            Result.error(error)
        }
    }

    private fun cacheExerciseTemplatesFromWorkout(fullWorkout: WorkoutResponse) {
        fullWorkout.exercises?.forEach { exercise ->
            exercise.exerciseTemplateId?.let { templateId ->
                val cacheKey = CacheKeys.EXERCISE_TEMPLATES_FROM_EVENTS
                val currentCache = cacheManager.get<Map<String, String>>(
                    cacheKey,
                    CacheTTL.EXERCISE_TEMPLATES_FROM_EVENTS
                ) ?: emptyMap()
                if (!currentCache.containsKey(templateId)) {
                    cacheManager.put(cacheKey, currentCache + (templateId to exercise.title))
                }
            }
        }
    }

    companion object {
        private const val TAG = "WorkoutSync"
        private const val SYNC_DETAIL_CONCURRENCY = 3

        private const val EVENT_CREATED = "created"
        private const val EVENT_UPDATED = "updated"
        private const val EVENT_DELETED = "deleted"
        private val ISO_UTC_FORMATTER: java.time.format.DateTimeFormatter =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
                .withZone(java.time.ZoneOffset.UTC)
    }
}
