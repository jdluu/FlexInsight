package com.jdluu.flexinsight.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.core.errors.ErrorHandler
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.health.HealthConnectDataSource
import com.jdluu.flexinsight.domain.preferences.ApiKeyRepository
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import com.jdluu.flexinsight.ui.common.UiError
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The four setup steps, in order. The stored step index is the ordinal. */
enum class OnboardingStep { API_KEY, SYNC, HEALTH, AI }

/** What the first sync did, so the sync step can say so instead of just stopping. */
sealed interface OnboardingSyncResult {
    data class Synced(val workoutCount: Int) : OnboardingSyncResult
    data class Failed(val error: UiError) : OnboardingSyncResult
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.API_KEY,
    val apiKeyInput: String = "",
    /** The key the user typed passes the format check; Save is enabled only then. */
    val apiKeyLooksValid: Boolean = false,
    val apiKeySaveError: UiError? = null,
    val isSyncing: Boolean = false,
    val syncResult: OnboardingSyncResult? = null,
    val healthConnectAvailable: Boolean = false,
    /** Health Connect permissions to request when the user agrees. */
    val healthPermissions: Set<String> = emptySet(),
    val aiStatus: AiFeatureStatus? = null,
    val isCheckingAi: Boolean = false,
    /** Debug-build stub responses are on, so the AI status is not the device's. */
    val usesAiStubs: Boolean = false,
    val isComplete: Boolean = false
) {
    val stepNumber: Int get() = step.ordinal + 1
    val stepCount: Int get() = OnboardingStep.entries.size
}

/** Drives first-run setup: API key, first sync, Health Connect, and the on-device AI check. */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val userPreferences: UserPreferencesRepository,
    private val apiKeyRepository: ApiKeyRepository,
    private val hevySyncSource: HevySyncSource,
    private val syncCompleteListener: SyncCompleteListener,
    private val workoutQueryRepository: WorkoutQueryRepository,
    private val healthConnect: HealthConnectDataSource,
    private val aiClient: FlexAIClient
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OnboardingUiState(
            healthConnectAvailable = healthConnect.isSdkAvailable(),
            healthPermissions = healthConnect.requiredPermissions
        )
    )
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val hasApiKey = apiKeyRepository.hasApiKey()
            val saved = userPreferences.getOnboardingStep()
            val resumed = OnboardingStep.entries.getOrElse(saved) { OnboardingStep.AI }
            // Never allow restored onboarding step prefs to bypass API key entry.
            val step = when {
                !hasApiKey -> OnboardingStep.API_KEY
                resumed == OnboardingStep.API_KEY -> OnboardingStep.SYNC
                else -> resumed
            }
            _uiState.update { it.copy(step = step, usesAiStubs = userPreferences.getForceAiEnable()) }
        }
    }

    fun onApiKeyChange(value: String) {
        _uiState.update {
            it.copy(
                apiKeyInput = value,
                apiKeyLooksValid = apiKeyRepository.isValidApiKeyFormat(value.trim()),
                apiKeySaveError = null
            )
        }
    }

    fun saveApiKey() {
        val key = _uiState.value.apiKeyInput.trim()
        if (!apiKeyRepository.isValidApiKeyFormat(key)) return
        viewModelScope.launch {
            try {
                apiKeyRepository.saveApiKey(key)
                goTo(OnboardingStep.SYNC)
            } catch (e: Exception) {
                _uiState.update { it.copy(apiKeySaveError = UiError.fromApiError(ErrorHandler.handleError(e))) }
            }
        }
    }

    fun sync() {
        if (_uiState.value.isSyncing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, syncResult = null) }
            val result = when (val outcome = hevySyncSource.syncAll()) {
                is Result.Success -> {
                    syncCompleteListener.onSyncComplete()
                    OnboardingSyncResult.Synced(workoutQueryRepository.getWorkoutCount().first())
                }
                is Result.Error -> OnboardingSyncResult.Failed(UiError.fromApiError(outcome.error))
            }
            _uiState.update { it.copy(isSyncing = false, syncResult = result) }
        }
    }

    fun continueFromSync() = goTo(OnboardingStep.HEALTH)

    fun skipHealthConnect() = goTo(OnboardingStep.AI)

    /** Called with what the Health Connect sheet granted; reading is enough to turn it on. */
    fun onHealthPermissionsResult(granted: Set<String>) {
        viewModelScope.launch {
            val read = healthConnect.readPermissions
            userPreferences.setHealthConnectEnabled(read.isNotEmpty() && granted.containsAll(read))
            goTo(OnboardingStep.AI)
        }
    }

    fun checkAiStatus() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingAi = true) }
            val status = runCatching { aiClient.getFeatureStatus() }.getOrDefault(AiFeatureStatus.Unavailable)
            _uiState.update { it.copy(aiStatus = status, isCheckingAi = false) }
        }
    }

    fun finish() {
        viewModelScope.launch {
            if (!apiKeyRepository.hasApiKey()) {
                goTo(OnboardingStep.API_KEY)
                return@launch
            }
            userPreferences.setOnboardingStep(OnboardingStep.entries.size)
            userPreferences.setOnboardingComplete(true)
            _uiState.update { it.copy(isComplete = true) }
        }
    }

    private fun goTo(step: OnboardingStep) {
        _uiState.update { it.copy(step = step) }
        viewModelScope.launch { userPreferences.setOnboardingStep(step.ordinal) }
    }
}
