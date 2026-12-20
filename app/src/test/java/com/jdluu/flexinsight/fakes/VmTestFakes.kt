package com.jdluu.flexinsight.fakes

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.core.network.NetworkState
import com.jdluu.flexinsight.domain.ai.AiContextProvider
import com.jdluu.flexinsight.domain.ai.AiContextSnapshot
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.AiPreparation
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.cache.CacheCleaner
import com.jdluu.flexinsight.domain.health.HealthConnectDataSource
import com.jdluu.flexinsight.domain.health.HealthConnectSnapshot
import com.jdluu.flexinsight.domain.model.CreateRoutineDraft
import com.jdluu.flexinsight.domain.model.DailyDurationData
import com.jdluu.flexinsight.domain.model.DayInfo
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.ExerciseHistory
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.model.MuscleGroupProgress
import com.jdluu.flexinsight.domain.model.PRDetails
import com.jdluu.flexinsight.domain.model.PeriodComparison
import com.jdluu.flexinsight.domain.model.PlannedWorkout
import com.jdluu.flexinsight.domain.model.ProfileInfo
import com.jdluu.flexinsight.domain.model.Routine
import com.jdluu.flexinsight.domain.model.RoutineFolder
import com.jdluu.flexinsight.domain.model.Set
import com.jdluu.flexinsight.domain.model.SingleWorkoutStats
import com.jdluu.flexinsight.domain.model.VolumeBalance
import com.jdluu.flexinsight.domain.model.VolumeTrend
import com.jdluu.flexinsight.domain.model.WeeklyGoalProgress
import com.jdluu.flexinsight.domain.model.WeeklyProgress
import com.jdluu.flexinsight.domain.model.WeeklyVolumeData
import com.jdluu.flexinsight.domain.model.Workout
import com.jdluu.flexinsight.domain.preferences.ApiKeyRepository
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.ProfileRepository
import com.jdluu.flexinsight.domain.repository.RoutineRepository
import com.jdluu.flexinsight.domain.repository.StatsMutationRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutMutationRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import com.jdluu.flexinsight.domain.sync.SyncStatusRepository
import com.jdluu.flexinsight.widget.WidgetUpdater
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/**
 * Hand-written scriptable workout repository double for view-model tests.
 */
class ScriptableWorkoutRepository : WorkoutQueryRepository, WorkoutMutationRepository {
    var recentWorkouts: List<Workout> = emptyList()
    var recentWorkoutsError: Exception? = null

    var workouts: List<Workout> = emptyList()
    var workoutsError: Exception? = null

    var workoutById: Workout? = null
    var mostRecentSyncedTimestamp: Long? = null

    var exercisesByWorkoutId: Map<String, List<Exercise>> = emptyMap()
    var exercisesError: Exception? = null
    var setsByExerciseId: Map<String, List<Set>> = emptyMap()

    override fun invalidateApiService() {}

    override fun getWorkouts(): Flow<List<Workout>> {
        workoutsError?.let { error -> return flow { throw error } }
        return flowOf(workouts)
    }

    override fun getRecentWorkouts(limit: Int): Flow<List<Workout>> {
        recentWorkoutsError?.let { error -> return flow { throw error } }
        return flowOf(recentWorkouts.take(limit))
    }

    override suspend fun getWorkoutById(workoutId: String): Result<Workout> =
        workoutById?.let { Result.Success(it) } ?: Result.Error(ApiError.Unknown("Workout not found"))

    override fun getWorkoutByIdFlow(workoutId: String): Flow<Workout?> = flowOf(workoutById)

    override fun getWorkoutCount(): Flow<Int> = flowOf(workouts.size)

    override suspend fun getExercisesByWorkoutId(workoutId: String): List<Exercise> {
        exercisesError?.let { throw it }
        return exercisesByWorkoutId[workoutId].orEmpty()
    }

    override suspend fun getSetsByExerciseId(exerciseId: String): List<Set> =
        setsByExerciseId[exerciseId].orEmpty()

    override fun getWorkoutsByDateRange(startTimestamp: Long, endTimestamp: Long): Flow<List<Workout>> =
        flowOf(workouts.filter { it.startTime in startTimestamp..endTimestamp })

    override suspend fun getMostRecentSyncedTimestamp(): Long? = mostRecentSyncedTimestamp

    override suspend fun saveWorkout(workout: Workout, exercises: List<Exercise>, sets: List<Set>) {}

    override suspend fun syncWorkouts(): Result<Unit> = Result.Success(Unit)
}

/**
 * Hand-written scriptable stats repository double for view-model tests.
 */
class ScriptableStatsRepository : StatsQueryRepository, StatsMutationRepository {
    var workoutStats = TestDefaults.emptyStats
    var workoutStatsResult: SingleWorkoutStats = SingleWorkoutStats(0, 0, 0.0)
    var recentPRs: List<Set> = emptyList()
    var recentPrsError: Exception? = null
    var prsWithDetails: List<PRDetails> = emptyList()
    var prsError: Exception? = null
    var muscleGroupProgress: List<MuscleGroupProgress> = emptyList()
    var volumeTrend: VolumeTrend = VolumeTrend(0.0, 0.0, 0.0)
    var muscleRecovery: Map<MuscleGroup, Float> = emptyMap()
    var volumeBalance: VolumeBalance = VolumeBalance(0f, 0f, 0f, 0f)
    var consistencyDays: List<DayInfo> = emptyList()
    var periodComparison: PeriodComparison? = null
    var weeklyGoalProgress: WeeklyGoalProgress = WeeklyGoalProgress(0, 5, "Behind")
    var weekCalendar: List<DayInfo> = emptyList()
    var plannedForDay: (Long) -> List<PlannedWorkout> = { emptyList() }
    var weeklyProgress: List<WeeklyProgress> = emptyList()
    var profileInfo: ProfileInfo = ProfileInfo(null, null, false, 0, 0)

    override suspend fun calculateStats() = workoutStats

    override suspend fun calculateWorkoutStats(workout: Workout): SingleWorkoutStats = workoutStatsResult

    override fun getRecentPRs(limit: Int): Flow<List<Set>> {
        recentPrsError?.let { error -> return flow { throw error } }
        return flowOf(recentPRs)
    }

    override suspend fun getPRsWithDetails(limit: Int): List<PRDetails> {
        prsError?.let { throw it }
        return prsWithDetails.take(limit)
    }

    override suspend fun getAllPRsWithDetails(): List<PRDetails> {
        prsError?.let { throw it }
        return prsWithDetails
    }

    override suspend fun getMuscleGroupProgress(weeks: Int): List<MuscleGroupProgress> = muscleGroupProgress

    override suspend fun calculateVolumeTrend(weeks: Int) = volumeTrend

    override suspend fun getPeriodComparison(): PeriodComparison? = periodComparison

    override suspend fun getWeeklyVolumeData(weeks: Int) = emptyList<WeeklyVolumeData>()

    override suspend fun getDurationTrend(weeks: Int) = emptyList<DailyDurationData>()

    /** Every target the weekly goal was asked for, in order. */
    val weeklyGoalTargets = mutableListOf<Int>()
    override suspend fun getWeeklyGoalProgress(target: Int): WeeklyGoalProgress {
        weeklyGoalTargets += target
        return weeklyGoalProgress
    }

    override suspend fun getWeekCalendarData(): List<DayInfo> = weekCalendar

    override suspend fun getPlannedWorkoutsForDay(timestamp: Long): List<PlannedWorkout> =
        plannedForDay(timestamp)

    override suspend fun getVolumeBalance(weeks: Int): VolumeBalance = volumeBalance

    override suspend fun getWeeklyProgress(weeks: Int) = weeklyProgress

    override suspend fun getMemberSinceDate(): Long? = null

    override suspend fun calculateAccountAgeDays(): Int = 0

    override suspend fun getProfileInfo(hasApiKey: Boolean): ProfileInfo =
        profileInfo

    override suspend fun getConsistencyData(days: Int): List<DayInfo> = consistencyDays

    override suspend fun getMuscleRecoveryStatus(): Map<MuscleGroup, Float> = muscleRecovery

    override fun invalidateStatsCache() {}
    override suspend fun recomputePersonalRecords() {}
}

/**
 * Hand-written scriptable [ProfileRepository] double for view-model tests.
 */
class ScriptableProfileRepository(
    var profileInfo: ProfileInfo = ProfileInfo(null, null, false, 0, 0),
    var profileInfoError: Exception? = null
) : ProfileRepository {
    override suspend fun getProfileInfo(): ProfileInfo {
        profileInfoError?.let { throw it }
        return profileInfo
    }
}

/**
 * Hand-written scriptable [HevySyncSource] double for view-model tests.
 */
class ScriptableHevySyncSource : HevySyncSource {
    var syncResult: Result<Unit> = Result.Success(Unit)
    var syncGate: CompletableDeferred<Unit>? = null
    var syncCalls = 0
        private set

    override suspend fun syncAll(): Result<Unit> {
        syncCalls++
        syncGate?.await()
        return syncResult
    }
}

/**
 * Hand-written scriptable [CacheCleaner] double for settings view-model tests.
 */
class ScriptableCacheCleaner : CacheCleaner {
    var clearCacheCalls = 0
        private set

    override fun clearAll() {
        clearCacheCalls++
    }
}

/** Hand-written scriptable [RoutineRepository] double. */
class ScriptableRoutineRepository : RoutineRepository {
    var routines: List<Routine> = emptyList()
    var routineFolders: List<RoutineFolder> = emptyList()
    var createResult: Result<String> = Result.Success("routine-1")
    val createdDrafts = mutableListOf<CreateRoutineDraft>()

    override fun invalidateApiService() {}
    override suspend fun syncRoutines(): Result<Unit> = Result.Success(Unit)
    override fun getRoutines(): Flow<List<Routine>> = flowOf(routines)
    override suspend fun getRoutineById(routineId: String): Result<Routine> =
        routines.firstOrNull { it.id == routineId }?.let { Result.Success(it) }
            ?: Result.Error(ApiError.Unknown("not faked"))
    override suspend fun getRoutineFolders(): Result<List<RoutineFolder>> =
        Result.Success(routineFolders)
    override suspend fun createRoutine(draft: CreateRoutineDraft): Result<String> {
        createdDrafts += draft
        return createResult
    }
}

/** Hand-written scriptable [ExerciseRepository] double. */
class ScriptableExerciseRepository : ExerciseRepository {
    var allExercises: List<Exercise> = emptyList()
    var templateNameMapping: Result<Map<String, String>> = Result.Success(emptyMap())
    var muscleGroupForExercise: (Exercise) -> String? = { null }

    override fun invalidateApiService() {}
    override suspend fun getExerciseTemplateMapping(): Result<Map<String, String>> =
        templateNameMapping
    override suspend fun getExerciseTemplateNameMapping(): Result<Map<String, String>> =
        templateNameMapping
    override suspend fun getMuscleGroupForExercise(exercise: Exercise): String? =
        muscleGroupForExercise(exercise)
    override fun getExercisesByWorkoutId(workoutId: String): Flow<List<Exercise>> =
        flowOf(allExercises.filter { it.workoutId == workoutId })
    override fun getAllExercises(): Flow<List<Exercise>> = flowOf(allExercises)
    override suspend fun getExercisesByWorkoutIdSuspend(workoutId: String): List<Exercise> =
        allExercises.filter { it.workoutId == workoutId }
    override suspend fun getExerciseById(exerciseId: String): Exercise? =
        allExercises.firstOrNull { it.id == exerciseId }
    override suspend fun getExerciseHistory(templateId: String): Result<ExerciseHistory> =
        Result.Error(ApiError.Unknown("not faked"))
}

/** Static [AiContextProvider] for use cases that need a context snapshot text. */
class StaticAiContextProvider(
    private val text: String = "System Context - Hevy Training Data"
) : AiContextProvider {
    override suspend fun buildContext(userQuery: String?): AiContextSnapshot =
        AiContextSnapshot(
            text = text,
            hasWorkoutData = true,
            hasApiKey = true,
            workoutCount = 1,
            usesLiveExerciseHistory = false
        )
}

/**
 * NetworkMonitor is a final Android-bound class with no interface; tests stub its
 * state flow via MockK and drive transitions through the returned StateFlow.
 */
fun networkMonitorStub(
    initial: NetworkState = NetworkState.Unknown
): Pair<NetworkMonitor, MutableStateFlow<NetworkState>> {
    val flow = MutableStateFlow(initial)
    val monitor = mockk<NetworkMonitor> {
        every { networkState } returns flow
    }
    return monitor to flow
}

/** WidgetUpdater touches Glance app widgets; tests only observe that it was invoked. */
fun widgetUpdaterStub(): WidgetUpdater = mockk(relaxUnitFun = true)

/**
 * HealthConnectDataSource stub for unit tests.
 */
fun healthConnectRepositoryStub(
    sdkAvailable: Boolean = false,
    snapshot: HealthConnectSnapshot = HealthConnectSnapshot()
): HealthConnectDataSource = mockk {
    every { requiredPermissions } returns emptySet()
    every { readPermissions } returns emptySet()
    every { writePermissions } returns emptySet()
    every { isSdkAvailable() } returns sdkAvailable
    coEvery { readSnapshot() } returns snapshot
    coEvery { writeWorkoutsToHealthConnect(any()) } returns 0
}

/** In-memory [ApiKeyRepository] using the production format rule (10+ non-whitespace/control chars). */
class FakeApiKeyRepository : ApiKeyRepository {
    override val apiKeyFlow = MutableStateFlow<String?>(null)
    val savedKeys = mutableListOf<String>()

    override suspend fun hasApiKey(): Boolean = !apiKeyFlow.value.isNullOrBlank()
    override suspend fun getApiKey(): String? = apiKeyFlow.value
    override suspend fun saveApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        savedKeys += trimmed
        apiKeyFlow.value = trimmed
    }
    override suspend fun clearApiKey() {
        apiKeyFlow.value = null
    }
    override fun isValidApiKeyFormat(apiKey: String): Boolean =
        apiKey.length >= 10 && apiKey.none { it.isWhitespace() || it.isISOControl() }
}

/** In-memory [SyncStatusRepository]; tests set the flows directly. */
class FakeSyncStatusRepository : SyncStatusRepository {
    override val lastSyncAtFlow = MutableStateFlow<Long?>(null)
    override val pendingNewWorkoutsFlow = MutableStateFlow(0)
    override val pendingDeletedWorkoutsFlow = MutableStateFlow(0)

    override suspend fun clearPendingNewWorkouts() {
        pendingNewWorkoutsFlow.value = 0
    }
    override suspend fun clearPendingDeletedWorkouts() {
        pendingDeletedWorkoutsFlow.value = 0
    }
}

/** Counts finished syncs and, like the production coordinator, stamps the last sync time. */
class RecordingSyncCompleteListener(
    private val syncStatus: FakeSyncStatusRepository = FakeSyncStatusRepository()
) : SyncCompleteListener {
    var calls = 0
        private set

    override suspend fun onSyncComplete() {
        calls++
        syncStatus.lastSyncAtFlow.value = calls.toLong()
    }
}

/** Minimal FlexAIClient double for view models that only generate one-shot responses. */
class OneShotFakeAiClient(
    available: Boolean = false,
    var response: Result<String> = Result.Success("AI says hi")
) : FlexAIClient {
    /** Drives both [getFeatureStatus] and [status], so a test can flip readiness mid-way. */
    val statusFlow = MutableStateFlow(if (available) AiFeatureStatus.Ready else AiFeatureStatus.Unavailable)
    var available: Boolean
        get() = statusFlow.value == AiFeatureStatus.Ready
        set(value) {
            statusFlow.value = if (value) AiFeatureStatus.Ready else AiFeatureStatus.Unavailable
        }
    override val status: Flow<AiFeatureStatus> get() = statusFlow

    /** The text of every prompt sent, in order. */
    val prompts = mutableListOf<String>()
    val sentPrompts = mutableListOf<AiPrompt>()

    override suspend fun getFeatureStatus(): AiFeatureStatus = statusFlow.value
    override suspend fun modelName(): String? = null
    override fun prepare(): Flow<AiPreparation> = flowOf(AiPreparation.Ready)
    override suspend fun generate(prompt: AiPrompt): Result<String> {
        prompts += prompt.text
        sentPrompts += prompt
        return response
    }
    var planResult: Result<AiWorkoutPlan>? = null
    override suspend fun generatePlan(prompt: AiPrompt): Result<AiWorkoutPlan> {
        prompts += prompt.text
        sentPrompts += prompt
        return planResult ?: when (val r = response) {
            is Result.Success -> Result.Success(AiWorkoutPlan.parse(r.data))
            is Result.Error -> r
        }
    }
    override fun generateStream(prompt: AiPrompt): Flow<String> = emptyFlow()
}
