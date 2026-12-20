package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.core.errors.ErrorHandler
import com.jdluu.flexinsight.core.logger.AppLogger
import com.jdluu.flexinsight.domain.cache.CacheCleaner
import com.jdluu.flexinsight.domain.health.HealthConnectDataSource
import com.jdluu.flexinsight.domain.model.ProfileInfo
import com.jdluu.flexinsight.domain.preferences.ApiKeyRepository
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import com.jdluu.flexinsight.domain.repository.ProfileRepository
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import com.jdluu.flexinsight.domain.usecase.ExportCoachReportUseCase
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.core.network.NetworkState
import com.jdluu.flexinsight.ui.common.LoadingState
import com.jdluu.flexinsight.ui.common.UiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.jdluu.flexinsight.ui.common.UiText
import com.jdluu.flexinsight.ui.utils.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

data class SettingsUiState(
    val loadingState: LoadingState = LoadingState.Idle,
    val error: UiError? = null,
    val hasApiKey: Boolean = false,
    val apiKeyError: UiText? = null,
    val profileInfo: ProfileInfo? = null,
    val weeklyGoal: Int = 5,
    val theme: String = "System",
    val units: String = "Imperial",
    val syncState: LoadingState = LoadingState.Idle,
    val syncError: UiError? = null,
    val networkState: NetworkState = NetworkState.Unknown,
    val forceAiEnable: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val healthConnectEnabled: Boolean = false,
    val healthConnectWriteEnabled: Boolean = false,
    val healthConnectAvailable: Boolean = false
) {
    // Backward compatibility helpers
    val isLoading: Boolean
        get() = loadingState.isLoading
    val isSyncing: Boolean
        get() = syncState.isLoading
}


@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val hevySyncSource: HevySyncSource,
    private val cacheCleaner: CacheCleaner,
    private val userPreferences: UserPreferencesRepository,
    private val apiKeyRepository: ApiKeyRepository,
    private val networkMonitor: NetworkMonitor,
    private val healthConnectRepository: HealthConnectDataSource,
    private val syncCompleteListener: SyncCompleteListener,
    private val exportCoachReportUseCase: ExportCoachReportUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState(loadingState = LoadingState.Loading))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            networkMonitor.networkState.collect { state ->
                _uiState.update { it.copy(networkState = state) }
            }
        }

        viewModelScope.launch {
            loadSettingsData()

            // Observe API key availability without holding the secret in UI state
            apiKeyRepository.apiKeyFlow
                .map { !it.isNullOrBlank() }
                .distinctUntilChanged()
                .collect { hasKey ->
                    _uiState.update { it.copy(hasApiKey = hasKey) }
                }
        }

        viewModelScope.launch {
            userPreferences.forceAiEnableFlow.collect { enabled ->
                _uiState.update { it.copy(forceAiEnable = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferences.healthConnectEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(healthConnectEnabled = enabled) }
            }
        }
    }

    private fun loadSettingsData(isRefresh: Boolean = false) {
        viewModelScope.launch {
            try {
                if (!isRefresh) {
                    _uiState.update { it.copy(loadingState = LoadingState.Loading, error = null) }
                }

                // Load profile info
                val profileInfo = try {
                    profileRepository.getProfileInfo()
                } catch (e: Exception) {
                    AppLogger.e("Failed to load profile info", e, TAG)
                    null
                }

                // Load preferences
                val weeklyGoal = try {
                    userPreferences.getWeeklyGoal()
                } catch (e: Exception) {
                    AppLogger.e("Failed to load weekly goal", e, TAG)
                    5
                }

                val theme = try {
                    userPreferences.getTheme()
                } catch (e: Exception) {
                    AppLogger.e("Failed to load theme preference", e, TAG)
                    "System"
                }

                val units = try {
                    userPreferences.getUnits()
                } catch (e: Exception) {
                    AppLogger.e("Failed to load units preference", e, TAG)
                    "Imperial"
                }

                val forceAi = try {
                    userPreferences.getForceAiEnable()
                } catch (e: Exception) {
                    AppLogger.e("Failed to load force AI preference", e, TAG)
                    false
                }

                val notifications = try {
                    userPreferences.getNotificationsEnabled()
                } catch (e: Exception) {
                    AppLogger.e("Failed to load notifications preference", e, TAG)
                    true
                }

                val healthEnabled = userPreferences.getHealthConnectEnabled()
                val healthWrite = userPreferences.getHealthConnectWriteEnabled()

                val displayName = try {
                    userPreferences.getDisplayName()
                } catch (e: Exception) {
                    AppLogger.e("Failed to load display name", e, TAG)
                    null
                }

                // Merge display name into profile info if exists
                val finalProfileInfo = if (displayName != null && profileInfo != null) {
                    profileInfo.copy(displayName = displayName)
                } else {
                    profileInfo
                }

                _uiState.update {
                    it.copy(
                        loadingState = LoadingState.Success,
                        profileInfo = finalProfileInfo,
                        weeklyGoal = weeklyGoal,
                        theme = theme,
                        units = units,
                        forceAiEnable = forceAi,
                        notificationsEnabled = notifications,
                        healthConnectEnabled = healthEnabled,
                        healthConnectWriteEnabled = healthWrite,
                        healthConnectAvailable = healthConnectRepository.isSdkAvailable(),
                        error = null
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
        }
    }

    /** Asks the device whether Gemini Nano is usable, rather than assuming it is. */
    fun syncData() {
        if (_uiState.value.isSyncing) return
        _uiState.update { it.copy(syncState = LoadingState.Loading, syncError = null) }

        viewModelScope.launch {
            try {
                when (val result = hevySyncSource.syncAll()) {
                    is com.jdluu.flexinsight.core.errors.Result.Success -> {
                        syncCompleteListener.onSyncComplete()
                        _uiState.update { it.copy(syncState = LoadingState.Success, syncError = null) }
                    }
                    is com.jdluu.flexinsight.core.errors.Result.Error -> {
                        _uiState.update {
                            it.copy(
                                syncState = LoadingState.Error(result.error),
                                syncError = UiError.fromApiError(result.error)
                            )
                        }
                        return@launch
                    }
                }
                // Reload profile info after sync (silent refresh)
                loadSettingsData(isRefresh = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val apiError = ErrorHandler.handleError(e)
                _uiState.update {
                    it.copy(
                        syncState = LoadingState.Error(apiError),
                        syncError = UiError.fromApiError(apiError)
                    )
                }
            }
        }
    }

    fun updateWeeklyGoal(goal: Int) {
        if (goal !in MIN_WEEKLY_GOAL..MAX_WEEKLY_GOAL) return
        viewModelScope.launch {
            try {
                userPreferences.setWeeklyGoal(goal)
                _uiState.update { it.copy(weeklyGoal = goal) }
            } catch (e: Exception) {
                val apiError = ErrorHandler.handleError(e)
                _uiState.update {
                    it.copy(
                        error = UiError.fromApiError(apiError)
                    )
                }
            }
        }
    }

    fun updateTheme(theme: String) {
        if (theme !in ALLOWED_THEMES) return
        safeLaunch(onError = { apiError ->
            _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
        }) {
            userPreferences.setTheme(theme)
            _uiState.update { it.copy(theme = theme) }
        }
    }

    fun updateUnits(units: String) {
        if (units !in ALLOWED_UNITS) return
        safeLaunch(onError = { apiError ->
            _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
        }) {
            userPreferences.setUnits(units)
            _uiState.update { it.copy(units = units) }
        }
    }

    fun updateForceAiEnable(enabled: Boolean) {
        safeLaunch(onError = { apiError ->
            _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
        }) {
            userPreferences.setForceAiEnable(enabled)
            _uiState.update { it.copy(forceAiEnable = enabled) }
        }
    }

    fun updateNotificationsEnabled(enabled: Boolean) {
        safeLaunch(onError = { apiError ->
            _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
        }) {
            userPreferences.setNotificationsEnabled(enabled)
            _uiState.update { it.copy(notificationsEnabled = enabled) }
        }
    }

    fun clearCache() {
        safeLaunch(onError = { apiError ->
            _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
        }) {
            cacheCleaner.clearAll()
            _uiState.update { it.copy(error = null) }
        }
    }

    fun updateDisplayName(name: String) {
        val sanitized = name.trim().take(MAX_DISPLAY_NAME_LENGTH)
        if (sanitized.isEmpty()) return
        safeLaunch(onError = { apiError ->
            _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
        }) {
            userPreferences.setDisplayName(sanitized)
            // Update local state immediately for responsiveness
            _uiState.update { state ->
                val currentProfile = state.profileInfo
                if (currentProfile != null) {
                    state.copy(profileInfo = currentProfile.copy(displayName = sanitized))
                } else {
                    state
                }
            }
        }
    }

    fun refresh() {
        loadSettingsData(isRefresh = true)
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun validateAndSaveApiKey(key: String, onSuccess: () -> Unit = {}) {
        val trimmedKey = key.trim()
        if (apiKeyRepository.isValidApiKeyFormat(trimmedKey)) {
            viewModelScope.launch {
                try {
                    apiKeyRepository.saveApiKey(trimmedKey)
                    _uiState.update { it.copy(hasApiKey = true, apiKeyError = null) }
                    refresh()
                    onSuccess()
                } catch (e: Exception) {
                    val apiError = ErrorHandler.handleError(e)
                    _uiState.update { it.copy(error = UiError.fromApiError(apiError)) }
                }
            }
        } else {
            _uiState.update { it.copy(apiKeyError = UiText.Resource(R.string.api_key_error_length)) }
        }
    }

    fun clearApiKeyError() {
        _uiState.update { it.copy(apiKeyError = null) }
    }

    fun setHealthConnectEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferences.setHealthConnectEnabled(enabled)
            _uiState.update { it.copy(healthConnectEnabled = enabled) }
        }
    }

    fun setHealthConnectWriteEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferences.setHealthConnectWriteEnabled(enabled)
            _uiState.update { it.copy(healthConnectWriteEnabled = enabled) }
        }
    }

    fun getHealthConnectPermissions(): Set<String> = healthConnectRepository.requiredPermissions

    fun getHealthConnectReadPermissions(): Set<String> = healthConnectRepository.readPermissions

    suspend fun exportCoachReport(): String = exportCoachReportUseCase()

    companion object {
        private const val TAG = "SettingsViewModel"
        private const val MIN_WEEKLY_GOAL = 1
        private const val MAX_WEEKLY_GOAL = 7
        private const val MAX_DISPLAY_NAME_LENGTH = 60
        private val ALLOWED_THEMES = setOf("System", "Light", "Dark")
        private val ALLOWED_UNITS = setOf("Metric", "Imperial")
    }
}
