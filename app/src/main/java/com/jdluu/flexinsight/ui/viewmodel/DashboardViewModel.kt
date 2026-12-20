package com.jdluu.flexinsight.ui.viewmodel

import java.time.temporal.ChronoUnit
import java.time.ZoneId
import java.time.LocalDate
import java.time.Instant
import com.jdluu.flexinsight.ui.common.toReadiness
import com.jdluu.flexinsight.domain.ai.InsightPrompts
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiPrompt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.ErrorHandler
import com.jdluu.flexinsight.core.logger.AppLogger
import com.jdluu.flexinsight.domain.model.Workout
import com.jdluu.flexinsight.domain.model.WorkoutStats
import com.jdluu.flexinsight.domain.model.WeeklyProgress
import com.jdluu.flexinsight.domain.model.SingleWorkoutStats
import com.jdluu.flexinsight.domain.model.ProfileInfo
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import com.jdluu.flexinsight.domain.repository.ProfileRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.core.network.NetworkState
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import com.jdluu.flexinsight.domain.sync.SyncStatusRepository
import com.jdluu.flexinsight.widget.WidgetUpdater
import com.jdluu.flexinsight.domain.calc.RecoveryScoreCalculator
import com.jdluu.flexinsight.domain.model.DeloadAlert
import com.jdluu.flexinsight.domain.model.LastSessionDelta
import com.jdluu.flexinsight.domain.model.TrainingLoadScore
import com.jdluu.flexinsight.domain.usecase.CalculateTrainingLoadUseCase
import com.jdluu.flexinsight.domain.usecase.DetectDeloadUseCase
import com.jdluu.flexinsight.domain.usecase.GetLastSessionDeltaUseCase
import com.jdluu.flexinsight.ui.common.LoadingState
import com.jdluu.flexinsight.ui.common.UiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

data class DashboardUiState(
    val loadingState: LoadingState = LoadingState.Idle,
    val error: UiError? = null,
    val profileInfo: ProfileInfo? = null,
    val latestWorkout: Workout? = null,
    val latestWorkoutStats: SingleWorkoutStats? = null,
    val workoutStats: WorkoutStats? = null,
    val weeklyProgress: List<WeeklyProgress> = emptyList(),
    val muscleGroupProgress: List<com.jdluu.flexinsight.domain.model.MuscleGroupProgress> = emptyList(),
    val networkState: NetworkState = NetworkState.Unknown,
    val units: String = "Imperial",
    val dailyInsight: String? = null,
    val isGeneratingInsight: Boolean = false,
    val muscleRecovery: Map<com.jdluu.flexinsight.domain.model.MuscleGroup, Float> = emptyMap(),
    val trainingLoad: TrainingLoadScore? = null,
    val deloadAlert: DeloadAlert? = null,
    val todayPlannedWorkout: com.jdluu.flexinsight.domain.model.PlannedWorkout? = null,
    val weeklyGoalProgress: com.jdluu.flexinsight.domain.model.WeeklyGoalProgress? = null,
    val lastSyncAt: Long? = null,
    val isSyncing: Boolean = false,
    val lastSessionDelta: LastSessionDelta? = null
) {
    // Backward compatibility helper
    val isLoading: Boolean
        get() = loadingState.isLoading
}


@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val workoutQueryRepository: WorkoutQueryRepository,
    private val statsQueryRepository: StatsQueryRepository,
    private val profileRepository: ProfileRepository,
    private val hevySyncSource: HevySyncSource,
    private val networkMonitor: NetworkMonitor,
    private val userPreferences: UserPreferencesRepository,
    private val aiClient: FlexAIClient,
    private val getWorkoutStatsUseCase: com.jdluu.flexinsight.domain.usecase.GetWorkoutStatsUseCase,
    private val getWeeklyProgressUseCase: com.jdluu.flexinsight.domain.usecase.GetWeeklyProgressUseCase,
    private val getMuscleRecoveryUseCase: com.jdluu.flexinsight.domain.usecase.GetMuscleRecoveryUseCase,
    private val calculateTrainingLoadUseCase: CalculateTrainingLoadUseCase,
    private val detectDeloadUseCase: DetectDeloadUseCase,
    private val getLastSessionDeltaUseCase: GetLastSessionDeltaUseCase,
    private val syncStatusRepository: SyncStatusRepository,
    private val syncCompleteListener: SyncCompleteListener,
    private val widgetUpdater: WidgetUpdater
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState(loadingState = LoadingState.Loading))
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        // Collect network state
        viewModelScope.launch {
            networkMonitor.networkState.collect { state ->
                _uiState.update { it.copy(networkState = state) }
            }
        }

        // Collect units preference
        viewModelScope.launch {
            userPreferences.unitsFlow.collect { units ->
                _uiState.update { it.copy(units = units) }
            }
        }

        viewModelScope.launch {
            syncStatusRepository.lastSyncAtFlow.collect { lastSync ->
                _uiState.update { it.copy(lastSyncAt = lastSync) }
            }
        }

        // A sync that finishes anywhere (onboarding, Settings, WorkManager) moves lastSyncAt;
        // reload so the dashboard never keeps showing pre-sync numbers. The first emission is
        // the stored value and is covered by the initial load below.
        viewModelScope.launch {
            syncStatusRepository.lastSyncAtFlow
                .distinctUntilChanged()
                .drop(1)
                .collect { loadDashboardData() }
        }

        loadDashboardData()
    }

    /**
     * @param syncError shown alongside freshly loaded data when the preceding sync only partly
     *   failed, so the error does not hide the workouts that did sync.
     */
    private fun loadDashboardData(syncError: UiError? = null) {
        viewModelScope.launch {
            try {
                _uiState.update { it.copy(loadingState = LoadingState.Loading, error = null) }

                // Load latest workout - use first() to get initial value instead of continuous collection
                val workouts = try {
                    workoutQueryRepository.getRecentWorkouts(limit = 1).first()
                } catch (e: Exception) {
                    val apiError = ErrorHandler.handleError(e)
                    _uiState.update {
                        it.copy(
                            error = UiError.fromApiError(apiError),
                            loadingState = LoadingState.Error(apiError)
                        )
                    }
                    return@launch
                }

                try {
                    val latestWorkout = workouts.firstOrNull()

                    // Execute independent fetches concurrently using async
                    coroutineScope {
                        val profileInfoDeferred = async {
                            try { profileRepository.getProfileInfo() } catch (e: Exception) {
                                AppLogger.e("Failed to load profile info", e, TAG)
                                null
                            }
                        }

                        val latestWorkoutStatsDeferred = async {
                            latestWorkout?.let {
                                try { statsQueryRepository.calculateWorkoutStats(it) } catch (e: Exception) {
                                    AppLogger.e("Failed to calculate latest workout stats", e, TAG)
                                    null
                                }
                            }
                        }

                        val statsDeferred = async {
                            try { getWorkoutStatsUseCase() } catch (e: Exception) {
                                AppLogger.e("Failed to calculate overall workout stats", e, TAG)
                                WorkoutStats(
                                    totalWorkouts = 0, totalVolume = 0.0, averageVolume = 0.0,
                                    totalSets = 0, totalDuration = 0L, averageDuration = 0L,
                                    bestWeekVolume = 0.0,
                                    bestWeekDate = null
                                )
                            }
                        }

                        val weeklyProgressDeferred = async {
                            try { getWeeklyProgressUseCase(weeks = 4) } catch (e: Exception) {
                                AppLogger.e("Failed to get weekly progress", e, TAG)
                                emptyList()
                            }
                        }

                        val muscleGroupProgressDeferred = async {
                            try { statsQueryRepository.getMuscleGroupProgress(weeks = 4) } catch (e: Exception) {
                                AppLogger.e("Failed to get muscle group progress", e, TAG)
                                emptyList()
                            }
                        }

                        val muscleRecoveryDeferred = async {
                            try { getMuscleRecoveryUseCase() } catch (e: Exception) {
                                AppLogger.e("Failed to get muscle recovery", e, TAG)
                                emptyMap()
                            }
                        }

                        val trainingLoadDeferred = async {
                            runCatching { calculateTrainingLoadUseCase() }.getOrNull()
                        }

                        val deloadDeferred = async {
                            runCatching { detectDeloadUseCase() }.getOrNull()
                        }

                        val todayPlannedDeferred = async {
                            runCatching {
                                // A finished session is history, not the next one to do.
                                statsQueryRepository.getPlannedWorkoutsForDay(System.currentTimeMillis())
                                    .firstOrNull { !it.isCompleted }
                            }.getOrNull()
                        }

                        val weeklyGoalDeferred = async {
                            runCatching {
                                val goalTarget = userPreferences.getWeeklyGoal()
                                statsQueryRepository.getWeeklyGoalProgress(goalTarget)
                            }.getOrNull()
                        }

                        val lastSessionDeltaDeferred = async {
                            runCatching { getLastSessionDeltaUseCase() }
                                .onFailure { AppLogger.e("Failed to compute last session delta", it, TAG) }
                                .getOrNull()
                        }

                        // Await all results
                        val profileInfo = profileInfoDeferred.await()
                        val latestWorkoutStats = latestWorkoutStatsDeferred.await()
                        val stats = statsDeferred.await()
                        val weeklyProgress = weeklyProgressDeferred.await()
                        val muscleGroupProgress = muscleGroupProgressDeferred.await()
                        val muscleRecovery = muscleRecoveryDeferred.await()
                        val trainingLoad = trainingLoadDeferred.await()
                        val deloadAlert = deloadDeferred.await()
                        val todayPlannedWorkout = todayPlannedDeferred.await()
                        val weeklyGoalProgress = weeklyGoalDeferred.await()
                        val lastSessionDelta = lastSessionDeltaDeferred.await()

                        _uiState.update {
                            it.copy(
                                loadingState = LoadingState.Success,
                                profileInfo = profileInfo,
                                latestWorkout = latestWorkout,
                                latestWorkoutStats = latestWorkoutStats,
                                workoutStats = stats,
                                weeklyProgress = weeklyProgress,
                                muscleGroupProgress = muscleGroupProgress,
                                muscleRecovery = muscleRecovery,
                                trainingLoad = trainingLoad,
                                deloadAlert = deloadAlert,
                                todayPlannedWorkout = todayPlannedWorkout,
                                weeklyGoalProgress = weeklyGoalProgress,
                                lastSessionDelta = lastSessionDelta,
                                error = syncError
                            )
                        }

                        widgetUpdater.updateFromDashboard(
                            weekSessions = weeklyProgress.firstOrNull()?.workoutCount ?: 0,
                            recoveryScore = RecoveryScoreCalculator.overallRecoveryScore(muscleRecovery),
                            nextWorkoutLabel = todayPlannedWorkout?.name
                        )

                        generateDailyInsight(
                            InsightPrompts.today(
                                sessionsThisWeek = weeklyProgress.firstOrNull()?.workoutCount ?: 0,
                                weeklyGoal = weeklyGoalProgress?.target,
                                latestSession = latestWorkout?.name,
                                daysSinceLatest = latestWorkout?.let {
                                    ChronoUnit.DAYS.between(
                                        Instant.ofEpochMilli(it.startTime).atZone(ZoneId.systemDefault()).toLocalDate(),
                                        LocalDate.now()
                                    ).toInt()
                                },
                                recovering = muscleRecovery.toReadiness(),
                                plannedToday = todayPlannedWorkout?.name
                            )
                        )
                    }

                } catch (e: Exception) {
                    val apiError = ErrorHandler.handleError(e)
                    _uiState.update {
                        it.copy(
                            loadingState = LoadingState.Error(apiError),
                            error = UiError.fromApiError(apiError)
                        )
                    }
                }
            } catch (e: Exception) {
                val apiError = ErrorHandler.handleError(e)
                _uiState.update {
                    it.copy(
                        loadingState = LoadingState.Error(apiError),
                        error = UiError.fromApiError(apiError)
                    )
                }
            }
        }
    }

    private suspend fun generateDailyInsight(prompt: String) {
        if (!aiClient.isAvailable()) return
        if (_uiState.value.dailyInsight != null) return

        _uiState.update { it.copy(isGeneratingInsight = true) }

        val result = aiClient.generate(AiPrompt(prompt, AiTask.INSIGHT))

        _uiState.update { it.copy(isGeneratingInsight = false) }

        if (result is com.jdluu.flexinsight.core.errors.Result.Success) {
            _uiState.update { it.copy(dailyInsight = result.data) }
        }
    }

    fun refresh() {
        loadDashboardData()
    }

    fun sync() {
        if (_uiState.value.isSyncing) return
        _uiState.update {
            it.copy(
                loadingState = LoadingState.Loading,
                isSyncing = true,
                error = null
            )
        }

        viewModelScope.launch {
            try {
                when (val result = hevySyncSource.syncAll()) {
                    is com.jdluu.flexinsight.core.errors.Result.Success -> {
                        // Records lastSyncAt, which triggers the reload collected in init.
                        syncCompleteListener.onSyncComplete()
                    }
                    is com.jdluu.flexinsight.core.errors.Result.Error -> {
                        // Part of a sync can fail (one endpoint) after workouts were saved, so
                        // reload what is on disk and show the error next to it.
                        loadDashboardData(syncError = UiError.fromApiError(result.error))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val apiError = ErrorHandler.handleError(e)
                _uiState.update {
                    it.copy(
                        loadingState = LoadingState.Error(apiError),
                        error = UiError.fromApiError(apiError)
                    )
                }
            } finally {
                _uiState.update { it.copy(isSyncing = false) }
            }
        }
    }

    companion object {
        private const val TAG = "DashboardViewModel"
    }
}

