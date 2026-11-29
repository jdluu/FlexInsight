package com.jdluu.flexinsight.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.domain.model.DayInfo
import com.jdluu.flexinsight.domain.model.MuscleGroupProgress
import com.jdluu.flexinsight.domain.model.PlannedWorkout
import com.jdluu.flexinsight.domain.model.Routine
import com.jdluu.flexinsight.domain.model.RoutineFolder
import com.jdluu.flexinsight.domain.model.VolumeBalance
import com.jdluu.flexinsight.domain.model.WeeklyGoalProgress
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.RoutineRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutMutationRepository
import com.jdluu.flexinsight.domain.ai.AiRoutineParser
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.util.ExerciseTemplateMatcher
import com.jdluu.flexinsight.ui.common.LoadingState
import com.jdluu.flexinsight.ui.common.UiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.jdluu.flexinsight.ui.utils.safeLaunch
import com.jdluu.flexinsight.data.preferences.UserPreferencesManager
import com.jdluu.flexinsight.core.errors.Result
import dagger.hilt.android.lifecycle.HiltViewModel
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
    val aiPlan: String? = null,
    val isGeneratingPlan: Boolean = false,
    val saveToHevyStatus: SaveToHevyStatus = SaveToHevyStatus.Idle,
    val viewOnlyMode: Boolean = true,
    val editBlockedMessage: String? = null,
    /** Whether this phone can run Gemini Nano; AI plan generation is only offered when true. */
    val isAiAvailable: Boolean = false
) {
    val isLoading: Boolean
        get() = loadingState.isLoading

    val hevyEditingEnabled: Boolean
        get() = !viewOnlyMode
}


@HiltViewModel
class PlannerViewModel @Inject constructor(
    private val statsQueryRepository: StatsQueryRepository,
    private val workoutMutationRepository: WorkoutMutationRepository,
    private val routineRepository: RoutineRepository,
    private val exerciseRepository: ExerciseRepository,
    private val aiClient: FlexAIClient,
    private val userPreferencesManager: UserPreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlannerUiState(loadingState = LoadingState.Loading))
    val uiState: StateFlow<PlannerUiState> = _uiState.asStateFlow()

    init {
        loadPlannerData()
        viewModelScope.launch {
            val available = runCatching { aiClient.isAvailable() }.getOrDefault(false)
            _uiState.update { it.copy(isAiAvailable = available) }
        }
        viewModelScope.launch {
            userPreferencesManager.viewOnlyModeFlow.collect { viewOnly ->
                _uiState.update { it.copy(viewOnlyMode = viewOnly) }
            }
        }
    }

    private fun blockHevyEdit(): Boolean {
        if (!_uiState.value.viewOnlyMode) return false
        _uiState.update {
            it.copy(
                editBlockedMessage = "Edits are disabled. Enable Hevy edits in Settings, or update workouts in the Hevy app."
            )
        }
        return true
    }

    fun clearEditBlockedMessage() {
        _uiState.update { it.copy(editBlockedMessage = null) }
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

            val weeklyGoalProgress = runCatching { statsQueryRepository.getWeeklyGoalProgress() }
                .getOrNull()
            val weekCalendarData = runCatching { statsQueryRepository.getWeekCalendarData() }
                .getOrDefault(emptyList())
            val routinesRequest = runCatching { routineRepository.getRoutines().first() }
                .getOrDefault(emptyList())
            val routineFolders = runCatching {
                (routineRepository.getRoutineFolders() as? Result.Success)?.data ?: emptyList()
            }.getOrDefault(emptyList())
            val volumeBalance = runCatching { statsQueryRepository.getVolumeBalance(weeks = 4) }
                .getOrNull()
            val muscleGroupProgress = runCatching { statsQueryRepository.getMuscleGroupProgress(weeks = 4) }
                .getOrDefault(emptyList())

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
                    error = null
                )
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

    fun markWorkoutAsComplete(workoutId: String, isCompleted: Boolean) {
        if (blockHevyEdit()) return
        safeLaunch(onError = { apiError ->
            _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
        }) {
            _uiState.update { state ->
                val updatedWorkouts = state.selectedDayWorkouts.map {
                    if (it.id == workoutId) it.copy(isCompleted = isCompleted) else it
                }
                state.copy(selectedDayWorkouts = updatedWorkouts)
            }

            val endTime = if (isCompleted) System.currentTimeMillis() else null
            val result = workoutMutationRepository.updateWorkoutStatus(workoutId, isCompleted, endTime)

            if (result is Result.Error) {
                _uiState.update { state ->
                    val revertedWorkouts = state.selectedDayWorkouts.map {
                        if (it.id == workoutId) it.copy(isCompleted = !isCompleted) else it
                    }
                    state.copy(
                        selectedDayWorkouts = revertedWorkouts,
                        error = UiError.fromApiError(result.error)
                    )
                }
            } else {
                loadPlannerData()
            }
        }
    }

    fun rescheduleWorkout(workoutId: String, newDate: Long) {
        if (blockHevyEdit()) return
        safeLaunch(onError = { apiError ->
            _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
        }) {
            val result = workoutMutationRepository.rescheduleWorkout(workoutId, newDate)
            if (result is Result.Success) {
                loadPlannerData()
            } else if (result is Result.Error) {
                _uiState.update {
                    it.copy(
                        error = UiError.fromApiError(result.error)
                    )
                }
            }
        }
    }

    /**
     * Generates an AI workout plan based on the user's current volume balance.
     */
    fun generateAIWorkout() {
        viewModelScope.launch {
            if (!aiClient.isAvailable()) {
                _uiState.update {
                    it.copy(aiPlan = "AI features are not available on this device.")
                }
                return@launch
            }

            _uiState.update { it.copy(isGeneratingPlan = true, aiPlan = null) }

            val balance = _uiState.value.volumeBalance
            val focus = if (balance != null) {
                "My volume balance is: " +
                        "Push=${(balance.push * 100).toInt()}%, " +
                        "Pull=${(balance.pull * 100).toInt()}%, " +
                        "Legs=${(balance.legs * 100).toInt()}%. "
            } else ""

            val prompt = "Create a structured gym workout plan for today. " +
                    focus +
                    "I am an intermediate lifter. " +
                    "Format it clearly with Exercise, Sets, and Reps. " +
                    "Keep it under 6 exercises."

            val result = aiClient.generateWorkoutPlan(prompt)

            _uiState.update { it.copy(isGeneratingPlan = false) }

            when (result) {
                is Result.Success -> {
                    _uiState.update { it.copy(aiPlan = result.data) }
                }
                is Result.Error -> {
                    _uiState.update {
                        it.copy(aiPlan = "Failed to generate plan. Please try again.")
                    }
                }
            }
        }
    }

    /**
     * Pushes the current AI-generated plan to Hevy as a new routine.
     * Creates a placeholder routine with the given title. The Hevy API requires
     * at least one exercise; a placeholder entry is used since structured parsing
     * of free-text AI output is unreliable without a dedicated schema.
     *
     * @param title The user-provided title for the routine.
     */
    fun pushRoutineToHevy(title: String) {
        val planText = _uiState.value.aiPlan ?: return
        if (blockHevyEdit()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(saveToHevyStatus = SaveToHevyStatus.Saving)
            }

            val templateNames = when (val mapping = exerciseRepository.getExerciseTemplateNameMapping()) {
                is Result.Success -> mapping.data
                else -> emptyMap()
            }
            val resolver: (String) -> String? = { name ->
                ExerciseTemplateMatcher.resolveTemplateId(name, templateNames)
            }
            val parseResult = AiRoutineParser.parse(
                planText = planText,
                title = title,
                templateIdResolver = resolver
            )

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
        }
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
}
