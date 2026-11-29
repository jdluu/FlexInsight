package com.jdluu.flexinsight.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    val pendingDeletedWorkouts: Int = 0
)

/** App-wide state for the activity shell: the theme and the post-sync snackbars. */
@HiltViewModel
class MainViewModel @Inject constructor(
    userPreferences: UserPreferencesRepository,
    private val syncStatusRepository: SyncStatusRepository
) : ViewModel() {

    val uiState: StateFlow<MainUiState> = combine(
        userPreferences.themeFlow,
        syncStatusRepository.pendingNewWorkoutsFlow,
        syncStatusRepository.pendingDeletedWorkoutsFlow,
        ::MainUiState
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MainUiState())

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
