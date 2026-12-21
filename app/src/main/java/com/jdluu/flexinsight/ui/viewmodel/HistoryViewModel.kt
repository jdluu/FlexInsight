package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.domain.ai.InsightPrompts
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiPrompt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.core.errors.ErrorHandler
import com.jdluu.flexinsight.domain.model.PersonalRecord
import com.jdluu.flexinsight.domain.model.Set
import com.jdluu.flexinsight.domain.model.Workout
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.WorkoutStats
import com.jdluu.flexinsight.domain.model.PRDetails
import com.jdluu.flexinsight.domain.model.VolumeTrend
import com.jdluu.flexinsight.domain.model.WeeklyVolumeData
import com.jdluu.flexinsight.domain.model.DailyDurationData
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.model.MuscleGroupProgress
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.ProfileRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import com.jdluu.flexinsight.ui.common.LoadingState
import com.jdluu.flexinsight.ui.common.UiError
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.jdluu.flexinsight.ui.utils.safeLaunch
import com.jdluu.flexinsight.ui.utils.toApiError
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

data class HistoryUiState(
    val loadingState: LoadingState = LoadingState.Idle,
    val error: UiError? = null,
    val allWorkouts: List<Workout> = emptyList(),
    val workouts: List<Workout> = emptyList(),
    val workoutStats: WorkoutStats? = null,
    val recentPRs: List<Set> = emptyList(),
    val workoutCount: Int = 0,
    val volumeTrend: VolumeTrend? = null,
    val weeklyVolumeData: List<WeeklyVolumeData> = emptyList(),
    val durationTrend: List<DailyDurationData> = emptyList(),
    val muscleGroupProgress: List<MuscleGroupProgress> = emptyList(),
    val muscleRecovery: Map<MuscleGroup, Float> = emptyMap(),
    val volumeBalance: com.jdluu.flexinsight.domain.model.VolumeBalance? = null,
    val consistencyData: List<com.jdluu.flexinsight.domain.model.DayInfo> = emptyList(),
    val prsWithDetails: List<PRDetails> = emptyList(),
    val exercises: List<Exercise> = emptyList(),
    val dateFilter: HistoryDateFilter = HistoryDateFilter.ALL_TIME,
    val muscleGroupFilter: String? = null,
    val units: String = "Imperial",
    val aiTrendAnalysis: String? = null,
    val isGeneratingTrend: Boolean = false,
    val compareData: ComparisonData? = null,
    val routineComparison: com.jdluu.flexinsight.domain.model.RoutineComparison? = null
) {
    val isLoading: Boolean
        get() = loadingState.isLoading
}

data class ComparisonData(
    val currentPeriodLabel: String,
    val previousPeriodLabel: String,
    val totalVolumeCurrent: Double,
    val totalVolumePrevious: Double,
    val totalWorkoutsCurrent: Int,
    val totalWorkoutsPrevious: Int,
    /** Average session length this month, in minutes. */
    val avgDurationCurrent: Long,
    /** Average session length last month, in minutes. */
    val avgDurationPrevious: Long
)


@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val workoutQueryRepository: WorkoutQueryRepository,
    private val statsQueryRepository: StatsQueryRepository,
    private val exerciseRepository: ExerciseRepository,
    private val profileRepository: ProfileRepository,
    private val userPreferences: UserPreferencesRepository,
    private val aiClient: FlexAIClient,
    private val getWorkoutStatsUseCase: com.jdluu.flexinsight.domain.usecase.GetWorkoutStatsUseCase,
    private val getPRDetailsUseCase: com.jdluu.flexinsight.domain.usecase.GetPRDetailsUseCase,
    private val getWeeklyProgressUseCase: com.jdluu.flexinsight.domain.usecase.GetWeeklyProgressUseCase,
    private val compareRoutineSessionsUseCase: com.jdluu.flexinsight.domain.usecase.CompareRoutineSessionsUseCase
) : ViewModel() {

    fun loadRoutineComparison(routineId: String?, routineName: String) {
        viewModelScope.launch {
            val comparison = compareRoutineSessionsUseCase(routineId, routineName)
            _uiState.update { it.copy(routineComparison = comparison) }
        }
    }

    private val _uiState = MutableStateFlow(HistoryUiState(loadingState = LoadingState.Loading))
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        // Collect units preference
        viewModelScope.launch {
            userPreferences.unitsFlow.collect { units ->
                _uiState.update { it.copy(units = units) }
            }
        }

        loadHistoryData()
    }

    private fun loadHistoryData() {
        safeLaunch(onError = { apiError ->
            _uiState.update {
                it.copy(
                    loadingState = LoadingState.Error(apiError),
                    error = UiError.fromApiError(apiError)
                )
            }
        }) {
            _uiState.update { it.copy(loadingState = LoadingState.Loading, error = null) }

            // Critical data: Workouts
            // If this fails, safeLaunch handles it as a critical error
            val workouts = workoutQueryRepository.getWorkouts().first()

            coroutineScope {
                val statsDeferred = async {
                    runCatching { getWorkoutStatsUseCase() }.getOrDefault(
                        WorkoutStats(
                            totalWorkouts = 0,
                            totalVolume = 0.0,
                            averageVolume = 0.0,
                            totalSets = 0,
                            totalDuration = 0L,
                            averageDuration = 0L,
                            bestWeekVolume = 0.0,
                            bestWeekDate = null
                        )
                    )
                }
                val countDeferred = async { runCatching { profileRepository.getProfileInfo().totalWorkouts }.getOrDefault(0) }
                val prsDeferred = async { runCatching { statsQueryRepository.getRecentPRs(limit = 10).first() }.getOrDefault(emptyList()) }
                val prsWithDetailsDeferred = async { runCatching { getPRDetailsUseCase(limit = 10) }.getOrDefault(emptyList()) }
                val volumeTrendDeferred = async { runCatching { statsQueryRepository.calculateVolumeTrend(weeks = 4) }.getOrNull() }
                val weeklyVolumeDataDeferred = async { runCatching { statsQueryRepository.getWeeklyVolumeData(weeks = 4) }.getOrDefault(emptyList()) }
                val durationTrendDeferred = async { runCatching { statsQueryRepository.getDurationTrend(weeks = 6) }.getOrDefault(emptyList()) }
                val muscleGroupProgressDeferred = async { runCatching { statsQueryRepository.getMuscleGroupProgress(weeks = 4) }.getOrDefault(emptyList()) }
                val muscleRecoveryDeferred = async { runCatching { statsQueryRepository.getMuscleRecoveryStatus() }.getOrDefault(emptyMap()) }
                val volumeBalanceDeferred = async { runCatching { statsQueryRepository.getVolumeBalance(weeks = 4) }.getOrNull() }
                val consistencyDataDeferred = async { runCatching { statsQueryRepository.getConsistencyData(days = 90) }.getOrDefault(emptyList()) }
                val exercisesDeferred = async { runCatching { exerciseRepository.getAllExercises().first() }.getOrDefault(emptyList()) }
                val periodComparisonDeferred = async { runCatching { statsQueryRepository.getPeriodComparison() }.getOrNull() }

                val stats = statsDeferred.await()
                val count = countDeferred.await()
                val prs = prsDeferred.await()
                val prsWithDetails = prsWithDetailsDeferred.await()
                val volumeTrend = volumeTrendDeferred.await()
                val weeklyVolumeData = weeklyVolumeDataDeferred.await()
                val durationTrend = durationTrendDeferred.await()
                val muscleGroupProgress = muscleGroupProgressDeferred.await()
                val muscleRecovery = muscleRecoveryDeferred.await()
                val volumeBalance = volumeBalanceDeferred.await()
                val consistencyData = consistencyDataDeferred.await()
                val exercises = exercisesDeferred.await()
                val periodComparison = periodComparisonDeferred.await()
                val comparisonData = periodComparison?.let {
                    ComparisonData(
                        currentPeriodLabel = it.currentPeriodLabel,
                        previousPeriodLabel = it.previousPeriodLabel,
                        totalVolumeCurrent = it.totalVolumeCurrent,
                        totalVolumePrevious = it.totalVolumePrevious,
                        totalWorkoutsCurrent = it.totalWorkoutsCurrent,
                        totalWorkoutsPrevious = it.totalWorkoutsPrevious,
                        avgDurationCurrent = it.avgDurationCurrent,
                        avgDurationPrevious = it.avgDurationPrevious
                    )
                }

                _uiState.update {
                    it.copy(
                        loadingState = LoadingState.Success,
                        allWorkouts = workouts,
                        workouts = workouts,
                        workoutStats = stats,
                        recentPRs = prs,
                        workoutCount = count,
                        volumeTrend = volumeTrend,
                        weeklyVolumeData = weeklyVolumeData,
                        durationTrend = durationTrend,
                        muscleGroupProgress = muscleGroupProgress,
                        muscleRecovery = muscleRecovery,
                        volumeBalance = volumeBalance,
                        consistencyData = consistencyData,
                        prsWithDetails = prsWithDetails,
                        exercises = exercises,
                        compareData = comparisonData,
                        error = null
                    )
                }

                val latestRoutine = workouts.firstOrNull { it.routineId != null && !it.isDeleted }
                val routineComparison = latestRoutine?.let {
                    compareRoutineSessionsUseCase(it.routineId, it.name ?: "Routine")
                }

                _uiState.update { it.copy(routineComparison = routineComparison) }

                generateTrendAnalysis(count, comparisonData)
            }
        }
    }

    private suspend fun generateTrendAnalysis(count: Int, comparison: ComparisonData?) {
        // Without a month to compare there is nothing the totals on screen do not already say.
        if (comparison == null || !aiClient.isAvailable()) return
        if (_uiState.value.aiTrendAnalysis != null) return

        _uiState.update { it.copy(isGeneratingTrend = true) }

        val prompt = InsightPrompts.monthlyProgress(
            totalWorkouts = count,
            currentMonth = comparison.currentPeriodLabel,
            previousMonth = comparison.previousPeriodLabel,
            workoutsCurrent = comparison.totalWorkoutsCurrent,
            workoutsPrevious = comparison.totalWorkoutsPrevious,
            volumeKgCurrent = comparison.totalVolumeCurrent,
            volumeKgPrevious = comparison.totalVolumePrevious,
            metric = userPreferences.getUnits() == UserPreferencesRepository.Defaults.METRIC
        )

        val result = aiClient.generate(AiPrompt(prompt, AiTask.INSIGHT))

        _uiState.update { it.copy(isGeneratingTrend = false) }

        if (result is com.jdluu.flexinsight.core.errors.Result.Success) {
            _uiState.update { it.copy(aiTrendAnalysis = result.data) }
        }
    }

    fun refresh() {
        loadHistoryData()
    }

    /** Narrows the workout list to [filter], keeping any muscle-group filter. */
    fun setDateFilter(filter: HistoryDateFilter) {
        _uiState.update { state ->
            state.copy(
                dateFilter = filter,
                workouts = applyMuscleGroupFilter(
                    filter.apply(state.allWorkouts, System.currentTimeMillis()),
                    state.muscleGroupFilter
                )
            )
        }
    }

    /**
     * Filters the workout list by muscle group.
     * Null clears the filter.
     */
    fun setMuscleGroupFilter(muscleGroup: String?) {
        _uiState.update { state ->
            val dateFiltered = state.dateFilter.apply(state.allWorkouts, System.currentTimeMillis())
            state.copy(
                muscleGroupFilter = muscleGroup,
                workouts = applyMuscleGroupFilter(dateFiltered, muscleGroup)
            )
        }
    }

    private fun applyMuscleGroupFilter(
        workouts: List<Workout>,
        muscleGroup: String?
    ): List<Workout> {
        if (muscleGroup == null) return workouts
        return workouts.filter { workout ->
            workout.name?.contains(muscleGroup, ignoreCase = true) == true
        }
    }
}
