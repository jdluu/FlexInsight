package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.core.logger.AppLogger
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.domain.usecase.BuildWorkoutPlanPromptUseCase
import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiPrompt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.domain.model.DayInfo
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.model.MuscleGroupProgress
import com.jdluu.flexinsight.domain.model.PlannedWorkout
import com.jdluu.flexinsight.domain.model.Routine
import com.jdluu.flexinsight.domain.model.RoutineFolder
import com.jdluu.flexinsight.domain.model.VolumeBalance
import com.jdluu.flexinsight.domain.model.WeeklyGoalProgress
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.RoutineRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.ai.AiRoutineParser
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.util.ExerciseTemplateMatcher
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
import com.jdluu.flexinsight.ui.common.UiText
import com.jdluu.flexinsight.ui.utils.safeLaunch
import com.jdluu.flexinsight.core.errors.Result
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * Represents the save-to-Hevy operation state.
 */
sealed interface SaveToHevyStatus {
    data object Idle : SaveToHevyStatus
    data object Saving : SaveToHevyStatus
    data class Success(
        val routineId: String,
        val matchedCount: Int,
        val unmatchedNames: List<String>
    ) : SaveToHevyStatus
    /** No exercise in the plan matched a Hevy template, so nothing was sent to Hevy. */
    data class NothingMatched(val unmatchedNames: List<String>) : SaveToHevyStatus
    data class Error(val message: String) : SaveToHevyStatus
}

data class PlannerUiState(
    val loadingState: LoadingState = LoadingState.Idle,
    val error: UiError? = null,
    val weeklyGoalProgress: WeeklyGoalProgress? = null,
    val weekCalendarData: List<DayInfo> = emptyList(),
    val selectedDayIndex: Int = 0,
    val selectedDayWorkouts: List<PlannedWorkout> = emptyList(),
    val routines: List<Routine> = emptyList(),
    val routineFolders: List<RoutineFolder> = emptyList(),
    val volumeBalance: VolumeBalance? = null,
    val muscleGroupProgress: List<MuscleGroupProgress> = emptyList(),
    val muscleRecovery: Map<MuscleGroup, Float> = emptyMap(),
    val aiPlan: AiWorkoutPlan? = null,
    /** Why no plan was produced; shown once, never as plan text that could be saved to Hevy. */
    val aiPlanError: UiText? = null,
    val isGeneratingPlan: Boolean = false,
    val saveToHevyStatus: SaveToHevyStatus = SaveToHevyStatus.Idle,
    /** Whether this phone can run Gemini Nano; AI plan generation is only offered when true. */
    val isAiAvailable: Boolean = false
) {
    val isLoading: Boolean
        get() = loadingState.isLoading
}


@HiltViewModel
class PlannerViewModel @Inject constructor(
    private val statsQueryRepository: StatsQueryRepository,
    private val routineRepository: RoutineRepository,
    private val exerciseRepository: ExerciseRepository,
    private val aiClient: FlexAIClient,
    private val buildWorkoutPlanPrompt: BuildWorkoutPlanPromptUseCase,
    private val userPreferences: UserPreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlannerUiState(loadingState = LoadingState.Loading))
    val uiState: StateFlow<PlannerUiState> = _uiState.asStateFlow()

    init {
        loadPlannerData()
        // Follows readiness, so the AI plan appears once Gemini Nano finishes downloading.
        viewModelScope.launch {
            aiClient.status.collect { status ->
                _uiState.update { it.copy(isAiAvailable = status == AiFeatureStatus.Ready) }
            }
        }
    }

    fun loadPlannerData() {
        safeLaunch(onError = { apiError ->
            _uiState.update {
                it.copy(
                    loadingState = LoadingState.Error(apiError),
                    error = UiError.fromApiError(apiError)
                )
            }
        }) {
            _uiState.update {
                it.copy(
                    loadingState = LoadingState.Loading,
                    error = null
                )
            }

            coroutineScope {
                // The goal the user set in Settings; without it the Planner always measured against 5.
                val weeklyGoalDeferred = async {
                    runCatching { statsQueryRepository.getWeeklyGoalProgress(userPreferences.getWeeklyGoal()) }.getOrNull()
                }
                val weekCalendarDeferred = async {
                    runCatching { statsQueryRepository.getWeekCalendarData() }.getOrDefault(emptyList())
                }
                val routinesDeferred = async {
                    runCatching { routineRepository.getRoutines().first() }.getOrDefault(emptyList())
                }
                val foldersDeferred = async {
                    runCatching { (routineRepository.getRoutineFolders() as? Result.Success)?.data ?: emptyList() }.getOrDefault(emptyList())
                }
                val balanceDeferred = async {
                    runCatching { statsQueryRepository.getVolumeBalance(weeks = 4) }.getOrNull()
                }
                val progressDeferred = async {
                    runCatching { statsQueryRepository.getMuscleGroupProgress(weeks = 4) }.getOrDefault(emptyList())
                }
                val recoveryDeferred = async {
                    runCatching { statsQueryRepository.getMuscleRecoveryStatus() }.getOrDefault(emptyMap())
                }

                val weeklyGoalProgress = weeklyGoalDeferred.await()
                val weekCalendarData = weekCalendarDeferred.await()
                val routinesRequest = routinesDeferred.await()
                val routineFolders = foldersDeferred.await()
                val volumeBalance = balanceDeferred.await()
                val muscleGroupProgress = progressDeferred.await()
                val muscleRecovery = recoveryDeferred.await()

                var selectedDayWorkouts = emptyList<PlannedWorkout>()
                var selectedDayIndex = _uiState.value.selectedDayIndex

                if (selectedDayIndex == 0 && weekCalendarData.isNotEmpty()) {
                    val today = System.currentTimeMillis()
                    val todayIndex = weekCalendarData.indexOfFirst { dayInfo ->
                        val dayStart = dayInfo.timestamp
                        val dayEnd = dayStart + 24 * 60 * 60 * 1000
                        today in dayStart until dayEnd
                    }
                    if (todayIndex >= 0) selectedDayIndex = todayIndex
                }

                if (weekCalendarData.isNotEmpty() && selectedDayIndex < weekCalendarData.size) {
                    selectedDayWorkouts = runCatching {
                        val selectedDay = weekCalendarData[selectedDayIndex]
                        statsQueryRepository.getPlannedWorkoutsForDay(selectedDay.timestamp)
                    }.getOrDefault(emptyList())
                }

                _uiState.update {
                    it.copy(
                        loadingState = LoadingState.Success,
                        weeklyGoalProgress = weeklyGoalProgress,
                        weekCalendarData = weekCalendarData,
                        selectedDayIndex = selectedDayIndex,
                        selectedDayWorkouts = selectedDayWorkouts,
                        routines = routinesRequest,
                        routineFolders = routineFolders,
                        volumeBalance = volumeBalance,
                        muscleGroupProgress = muscleGroupProgress,
                        muscleRecovery = muscleRecovery,
                        error = null
                    )
                }
            }
        }
    }

    fun selectDay(dayIndex: Int) {
        safeLaunch(onError = { apiError ->
            _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
        }) {
            val weekCalendarData = _uiState.value.weekCalendarData
            if (dayIndex in weekCalendarData.indices) {
                val selectedDay = weekCalendarData[dayIndex]
                val workouts = statsQueryRepository.getPlannedWorkoutsForDay(selectedDay.timestamp)

                _uiState.update {
                    it.copy(
                        selectedDayIndex = dayIndex,
                        selectedDayWorkouts = workouts
                    )
                }
            }
        }
    }

    fun refresh() {
        loadPlannerData()
    }

    /**
     * Plans today's workout from the user's own exercises, volume split and recovery.
     */
    fun generateAIWorkout() {
        if (_uiState.value.isGeneratingPlan) return
        _uiState.update { it.copy(isGeneratingPlan = true, aiPlan = null, aiPlanError = null) }

        viewModelScope.launch {
            try {
                if (!aiClient.isAvailable()) {
                    _uiState.update { it.copy(aiPlanError = UiText.Resource(R.string.planner_ai_unavailable)) }
                    return@launch
                }

                val request = buildWorkoutPlanPrompt()
                // Anything the model named that is not one of the user's exercises cannot be saved.
                val result = when (val generated = aiClient.generatePlan(request.prompt)) {
                    is Result.Success -> request.validate(generated.data).also { plan ->
                        val dropped = generated.data.exercises.size - plan.exercises.size
                        if (dropped > 0) {
                            AppLogger.d("Dropped $dropped planned exercises that were not in the user's list", TAG)
                        }
                    }.let { plan ->
                        if (plan.exercises.isEmpty()) Result.Error(ApiError.OnDeviceAi(ApiError.OnDeviceAi.Reason.EMPTY_RESPONSE))
                        else Result.Success(plan)
                    }
                    is Result.Error -> generated
                }

                when (result) {
                    is Result.Success -> {
                        _uiState.update { it.copy(aiPlan = result.data) }
                    }
                    is Result.Error -> {
                        _uiState.update { it.copy(aiPlanError = UiText.Resource(R.string.planner_ai_plan_failed)) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                AppLogger.e("AI workout plan generation failed (${e::class.simpleName})", tag = TAG)
                _uiState.update { it.copy(aiPlanError = UiText.Resource(R.string.planner_ai_plan_failed)) }
            } finally {
                _uiState.update { it.copy(isGeneratingPlan = false) }
            }
        }
    }

    /**
     * Saves the AI plan the user is previewing to Hevy as a new routine: FlexInsight's only write
     * to Hevy. Only exercises that match a Hevy template are sent; when none match, nothing is.
     *
     * @param title The routine title shown in Hevy.
     */
    fun pushRoutineToHevy(title: String) {
        if (_uiState.value.saveToHevyStatus == SaveToHevyStatus.Saving) return
        val plan = _uiState.value.aiPlan ?: return

        _uiState.update {
            it.copy(saveToHevyStatus = SaveToHevyStatus.Saving)
        }

        viewModelScope.launch {
            try {
                val templateNames = when (val mapping = exerciseRepository.getExerciseTemplateNameMapping()) {
                    is Result.Success -> mapping.data
                    else -> emptyMap()
                }
                val resolver: (String) -> String? = { name ->
                    ExerciseTemplateMatcher.resolveTemplateId(name, templateNames)
                }
                val parseResult = AiRoutineParser.toDraft(plan = plan, title = title, templateIdResolver = resolver)

                val draft = parseResult.draft
                if (draft == null) {
                    _uiState.update {
                        it.copy(saveToHevyStatus = SaveToHevyStatus.NothingMatched(parseResult.unmatchedExercises))
                    }
                    return@launch
                }

                val result = routineRepository.createRoutine(draft)

                _uiState.update { state ->
                    when (result) {
                        is Result.Success -> state.copy(
                            saveToHevyStatus = SaveToHevyStatus.Success(
                                routineId = result.data,
                                matchedCount = parseResult.matchedExercises.size,
                                unmatchedNames = parseResult.unmatchedExercises
                            )
                        )
                        is Result.Error -> state.copy(
                            saveToHevyStatus = SaveToHevyStatus.Error(result.error.message)
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                AppLogger.e("Failed to push routine (${e::class.simpleName})", tag = TAG)
                _uiState.update {
                    it.copy(saveToHevyStatus = SaveToHevyStatus.Error("Unable to save routine"))
                }
            }
        }
    }

    fun clearAiPlanError() {
        _uiState.update { it.copy(aiPlanError = null) }
    }

    fun clearAIPlan() {
        _uiState.update {
            it.copy(
                aiPlan = null,
                saveToHevyStatus = SaveToHevyStatus.Idle
            )
        }
    }

    fun clearSaveStatus() {
        _uiState.update {
            it.copy(saveToHevyStatus = SaveToHevyStatus.Idle)
        }
    }

    private companion object {
        const val TAG = "PlannerViewModel"
    }
}
