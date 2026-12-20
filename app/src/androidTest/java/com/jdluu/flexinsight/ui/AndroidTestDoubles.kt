package com.jdluu.flexinsight.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.AiPreparation
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.health.HealthConnectDataSource
import com.jdluu.flexinsight.domain.health.HealthConnectSnapshot
import com.jdluu.flexinsight.domain.model.DailyDurationData
import com.jdluu.flexinsight.domain.model.DayInfo
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.model.MuscleGroupProgress
import com.jdluu.flexinsight.domain.model.PRDetails
import com.jdluu.flexinsight.domain.model.PeriodComparison
import com.jdluu.flexinsight.domain.model.PlannedWorkout
import com.jdluu.flexinsight.domain.model.ProfileInfo
import com.jdluu.flexinsight.domain.model.Set
import com.jdluu.flexinsight.domain.model.SingleWorkoutStats
import com.jdluu.flexinsight.domain.model.VolumeBalance
import com.jdluu.flexinsight.domain.model.VolumeTrend
import com.jdluu.flexinsight.domain.model.WeeklyGoalProgress
import com.jdluu.flexinsight.domain.model.WeeklyProgress
import com.jdluu.flexinsight.domain.model.WeeklyVolumeData
import com.jdluu.flexinsight.domain.model.Workout
import com.jdluu.flexinsight.domain.model.WorkoutStats
import com.jdluu.flexinsight.domain.preferences.ApiKeyRepository
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import com.jdluu.flexinsight.ui.theme.FlexInsightTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

@Composable
internal fun ScaledFlexTestTheme(
    darkTheme: Boolean = false,
    fontScale: Float = 1.3f,
    content: @Composable () -> Unit
) {
    val currentDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = currentDensity.density,
            fontScale = fontScale
        )
    ) {
        FlexInsightTheme(darkTheme = darkTheme) {
            content()
        }
    }
}

internal class FakeTestUserPreferencesRepository : UserPreferencesRepository {
    override val weeklyGoalFlow = MutableStateFlow(UserPreferencesRepository.WEEKLY_GOAL)
    override val themeFlow = MutableStateFlow(UserPreferencesRepository.THEME)
    override val unitsFlow = MutableStateFlow(UserPreferencesRepository.UNITS)
    override val displayNameFlow = MutableStateFlow<String?>("Alex")
    override val forceAiEnableFlow = MutableStateFlow(false)
    override val notificationsEnabledFlow = MutableStateFlow(UserPreferencesRepository.NOTIFICATIONS_ENABLED)
    override val healthConnectEnabledFlow = MutableStateFlow(false)
    override val onboardingCompleteFlow = MutableStateFlow(false)
    override val recoveryMoodFlow = MutableStateFlow(UserPreferencesRepository.RECOVERY_MOOD)
    override val recoveryNotesFlow = MutableStateFlow("")

    private var onboardingStep = 0
    private var healthWriteEnabled = false

    override suspend fun getWeeklyGoal(): Int = weeklyGoalFlow.value
    override suspend fun setWeeklyGoal(goal: Int) { weeklyGoalFlow.value = goal }

    override suspend fun getTheme(): String = themeFlow.value
    override suspend fun setTheme(theme: String) { themeFlow.value = theme }

    override suspend fun getUnits(): String = unitsFlow.value
    override suspend fun setUnits(units: String) { unitsFlow.value = units }

    override suspend fun getDisplayName(): String? = displayNameFlow.value
    override suspend fun setDisplayName(name: String) { displayNameFlow.value = name }

    override suspend fun getForceAiEnable(): Boolean = forceAiEnableFlow.value
    override suspend fun setForceAiEnable(enabled: Boolean) { forceAiEnableFlow.value = enabled }

    override suspend fun getNotificationsEnabled(): Boolean = notificationsEnabledFlow.value
    override suspend fun setNotificationsEnabled(enabled: Boolean) { notificationsEnabledFlow.value = enabled }

    override suspend fun getHealthConnectEnabled(): Boolean = healthConnectEnabledFlow.value
    override suspend fun setHealthConnectEnabled(enabled: Boolean) { healthConnectEnabledFlow.value = enabled }
    override suspend fun getHealthConnectWriteEnabled(): Boolean = healthWriteEnabled
    override suspend fun setHealthConnectWriteEnabled(enabled: Boolean) { healthWriteEnabled = enabled }

    override suspend fun getOnboardingStep(): Int = onboardingStep
    override suspend fun setOnboardingStep(step: Int) { onboardingStep = step }
    override suspend fun setOnboardingComplete(complete: Boolean) { onboardingCompleteFlow.value = complete }

    override suspend fun setRecoveryMood(value: Float) { recoveryMoodFlow.value = value }
    override suspend fun setRecoveryNotes(notes: String) { recoveryNotesFlow.value = notes }
}

internal class FakeTestApiKeyRepository(
    initialKey: String? = null
) : ApiKeyRepository {
    override val apiKeyFlow = MutableStateFlow(initialKey)

    override suspend fun hasApiKey(): Boolean = !apiKeyFlow.value.isNullOrBlank()
    override suspend fun getApiKey(): String? = apiKeyFlow.value
    override suspend fun saveApiKey(apiKey: String) {
        apiKeyFlow.value = apiKey.trim()
    }
    override suspend fun clearApiKey() {
        apiKeyFlow.value = null
    }
    override fun isValidApiKeyFormat(apiKey: String): Boolean =
        apiKey.length >= 10 && apiKey.none { it.isWhitespace() || it.isISOControl() }
}

internal class FakeTestHevySyncSource : HevySyncSource {
    override suspend fun syncAll(): Result<Unit> = Result.Success(Unit)
}

internal class FakeTestSyncCompleteListener : SyncCompleteListener {
    override suspend fun onSyncComplete() = Unit
}

internal class FakeTestWorkoutQueryRepository(
    private val workoutCount: Int = 1
) : WorkoutQueryRepository {
    override fun invalidateApiService() = Unit
    override fun getWorkouts(): Flow<List<Workout>> = flowOf(emptyList())
    override fun getRecentWorkouts(limit: Int): Flow<List<Workout>> = flowOf(emptyList())
    override suspend fun getWorkoutById(workoutId: String): Result<Workout> =
        Result.Error(ApiError.Unknown("Not found"))
    override fun getWorkoutByIdFlow(workoutId: String): Flow<Workout?> = flowOf(null)
    override fun getWorkoutCount(): Flow<Int> = flowOf(workoutCount)
    override suspend fun getExercisesByWorkoutId(workoutId: String): List<Exercise> = emptyList()
    override suspend fun getSetsByExerciseId(exerciseId: String): List<Set> = emptyList()
    override fun getWorkoutsByDateRange(startTimestamp: Long, endTimestamp: Long): Flow<List<Workout>> =
        flowOf(emptyList())
    override suspend fun getMostRecentSyncedTimestamp(): Long? = null
}

internal class FakeTestHealthConnectDataSource : HealthConnectDataSource {
    override val requiredPermissions: kotlin.collections.Set<String> = emptySet()
    override fun isSdkAvailable(): Boolean = false
    override suspend fun readSnapshot(): HealthConnectSnapshot = HealthConnectSnapshot()
    override suspend fun writeWorkoutsToHealthConnect(workouts: List<Workout>): Int = 0
}

internal class FakeTestAiClient : FlexAIClient {
    override val status: Flow<AiFeatureStatus> = flowOf(AiFeatureStatus.Unavailable)
    override suspend fun getFeatureStatus(): AiFeatureStatus = AiFeatureStatus.Unavailable
    override suspend fun modelName(): String? = null
    override fun prepare(): Flow<AiPreparation> = emptyFlow()
    override suspend fun generate(prompt: AiPrompt): Result<String> =
        Result.Error(ApiError.Unknown("Unavailable"))
    override suspend fun generatePlan(prompt: AiPrompt): Result<AiWorkoutPlan> =
        Result.Error(ApiError.Unknown("Unavailable"))
    override fun generateStream(prompt: AiPrompt): Flow<String> = emptyFlow()
}

internal class FakeTestStatsQueryRepository(
    private val muscleRecovery: Map<MuscleGroup, Float> = mapOf(
        MuscleGroup.CHEST to 0.85f,
        MuscleGroup.BACK to 0.70f,
        MuscleGroup.LEGS to 0.45f
    )
) : StatsQueryRepository {
    override suspend fun calculateStats(): WorkoutStats = WorkoutStats(
        totalWorkouts = 4,
        totalVolume = 12_000.0,
        averageVolume = 3_000.0,
        totalSets = 48,
        totalDuration = 180L,
        averageDuration = 45L,
        bestWeekVolume = 6_500.0,
        bestWeekDate = null
    )

    override suspend fun calculateWorkoutStats(workout: Workout): SingleWorkoutStats =
        SingleWorkoutStats(0, 0, 0.0)

    override fun getRecentPRs(limit: Int): Flow<List<Set>> = flowOf(emptyList())
    override suspend fun getPRsWithDetails(limit: Int): List<PRDetails> = emptyList()
    override suspend fun getAllPRsWithDetails(): List<PRDetails> = emptyList()
    override suspend fun getMuscleGroupProgress(weeks: Int): List<MuscleGroupProgress> = emptyList()
    override suspend fun calculateVolumeTrend(weeks: Int): VolumeTrend = VolumeTrend(0.0, 0.0, 0.0)
    override suspend fun getPeriodComparison(): PeriodComparison? = null
    override suspend fun getWeeklyVolumeData(weeks: Int): List<WeeklyVolumeData> = emptyList()
    override suspend fun getDurationTrend(weeks: Int): List<DailyDurationData> = emptyList()
    override suspend fun getWeeklyGoalProgress(target: Int): WeeklyGoalProgress =
        WeeklyGoalProgress(2, target, "On Track")
    override suspend fun getWeekCalendarData(): List<DayInfo> = emptyList()
    override suspend fun getPlannedWorkoutsForDay(timestamp: Long): List<PlannedWorkout> = emptyList()
    override suspend fun getVolumeBalance(weeks: Int): VolumeBalance = VolumeBalance(0f, 0f, 0f, 0f)
    override suspend fun getWeeklyProgress(weeks: Int): List<WeeklyProgress> = emptyList()
    override suspend fun getMemberSinceDate(): Long? = null
    override suspend fun calculateAccountAgeDays(): Int = 0
    override suspend fun getProfileInfo(hasApiKey: Boolean): ProfileInfo =
        ProfileInfo(null, null, hasApiKey, 0, 0)
    override suspend fun getConsistencyData(days: Int): List<DayInfo> = emptyList()
    override suspend fun getMuscleRecoveryStatus(): Map<MuscleGroup, Float> = muscleRecovery
}
