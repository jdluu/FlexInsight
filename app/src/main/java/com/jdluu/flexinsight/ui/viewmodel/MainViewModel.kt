package com.jdluu.flexinsight.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.domain.preferences.ApiKeyRepository
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import com.jdluu.flexinsight.domain.sync.SyncStatusRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val theme: String = UserPreferencesRepository.Defaults.THEME,
    /** Workouts the last sync added that the user has not been told about yet. */
    val pendingNewWorkouts: Int = 0,
    /** Workouts the last sync removed that the user has not been told about yet. */
    val pendingDeletedWorkouts: Int = 0,
    /** Setup is unfinished or the Hevy key is gone; null until storage has answered. */
    val needsOnboarding: Boolean? = null
)

/** App-wide state for the activity shell: theme, post-sync snackbars, and whether setup is needed. */
@HiltViewModel
class MainViewModel @Inject constructor(
    userPreferences: UserPreferencesRepository,
    apiKeyRepository: ApiKeyRepository,
    private val syncStatusRepository: SyncStatusRepository
) : ViewModel() {

    private val needsOnboarding = combine(
        userPreferences.onboardingCompleteFlow,
        apiKeyRepository.apiKeyFlow
    ) { complete, apiKey -> !complete || apiKey.isNullOrBlank() }

    val uiState: StateFlow<MainUiState> = combine(
        userPreferences.themeFlow,
        syncStatusRepository.pendingNewWorkoutsFlow,
        syncStatusRepository.pendingDeletedWorkoutsFlow,
        needsOnboarding
    ) { theme, newWorkouts, deletedWorkouts, onboarding ->
        MainUiState(theme, newWorkouts, deletedWorkouts, onboarding)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MainUiState())

    fun onNewWorkoutsAnnounced() {
        viewModelScope.launch { syncStatusRepository.clearPendingNewWorkouts() }
    }

    fun onDeletedWorkoutsAnnounced() {
        viewModelScope.launch { syncStatusRepository.clearPendingDeletedWorkouts() }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
