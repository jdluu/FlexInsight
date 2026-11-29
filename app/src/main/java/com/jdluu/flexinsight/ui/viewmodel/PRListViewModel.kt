package com.jdluu.flexinsight.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.domain.model.PRDetails
import com.jdluu.flexinsight.data.preferences.UserPreferencesManager
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.ui.common.LoadingState
import com.jdluu.flexinsight.ui.common.UiError
import com.jdluu.flexinsight.ui.utils.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PRListUiState(
    val loadingState: LoadingState = LoadingState.Idle,
    val prs: List<PRDetails> = emptyList(),
    val error: UiError? = null,
    val units: String = "Imperial"
)

@HiltViewModel
class PRListViewModel @Inject constructor(
    private val statsQueryRepository: StatsQueryRepository,
    private val userPreferencesManager: UserPreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(PRListUiState(loadingState = LoadingState.Loading))
    val uiState: StateFlow<PRListUiState> = _uiState.asStateFlow()

    init {
        // Collect units preference
        viewModelScope.launch {
            userPreferencesManager.unitsFlow.collect { units ->
                _uiState.update { it.copy(units = units) }
            }
        }
        loadPRs()
    }

    fun loadPRs() {
        safeLaunch(onError = { apiError ->
            _uiState.update {
                it.copy(
                    loadingState = LoadingState.Error(apiError),
                    error = UiError.fromApiError(apiError)
                )
            }
        }) {
            _uiState.update { it.copy(loadingState = LoadingState.Loading, error = null) }
            
            // Fetch all PRs (up to 100 for now)
            val prs = statsQueryRepository.getAllPRsWithDetails()
            
            _uiState.update {
                it.copy(
                    loadingState = LoadingState.Success,
                    prs = prs,
                    error = null
                )
            }
        }
    }
}
