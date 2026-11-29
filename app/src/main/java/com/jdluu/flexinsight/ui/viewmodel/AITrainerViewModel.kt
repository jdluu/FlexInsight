package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.domain.preferences.ApiKeyStatusSource
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.logger.AppLogger
import com.jdluu.flexinsight.domain.ai.AiContextSnapshot
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.AiGenerationException
import com.jdluu.flexinsight.domain.ai.AiPreparation
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiTurn
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import com.jdluu.flexinsight.domain.sync.SyncScheduler
import com.jdluu.flexinsight.domain.usecase.BuildAiContextUseCase
import com.jdluu.flexinsight.ui.screens.aitrainer.parts.ChatMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

data class AITrainerUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isTyping: Boolean = false,
    val isAiAvailable: Boolean = true,
    val aiStatusMessage: String? = null,
    val isPreparingModel: Boolean = false,
    val isSyncingHevyData: Boolean = false,
    val hasHevyData: Boolean = false,
    val hevyWorkoutCount: Int = 0,
    val error: String? = null,
    val usesLiveExerciseHistory: Boolean = false,
    val isOfflineAi: Boolean = true
)

@HiltViewModel
class AITrainerViewModel @Inject constructor(
    private val aiClient: FlexAIClient,
    private val buildAiContextUseCase: BuildAiContextUseCase,
    private val hevySyncSource: HevySyncSource,
    private val apiKeyManager: ApiKeyStatusSource,
    private val syncScheduler: SyncScheduler,
    private val syncCompleteListener: SyncCompleteListener,
    private val workoutQueryRepository: WorkoutQueryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AITrainerUiState())
    val uiState: StateFlow<AITrainerUiState> = _uiState.asStateFlow()

    private var systemContext: String? = null

    init {
        // The header reports synced Hevy data whether or not this phone can run the model.
        viewModelScope.launch {
            workoutQueryRepository.getWorkoutCount().collect { count ->
                _uiState.update { it.copy(hevyWorkoutCount = count, hasHevyData = count > 0) }
            }
        }
        checkAiAvailability()
    }

    private fun checkAiAvailability() {
        viewModelScope.launch {
            val status = aiClient.getFeatureStatus()
            if (status == AiFeatureStatus.Unavailable) {
                val message = status.toUserMessage()
                _uiState.update {
                    it.copy(
                        isAiAvailable = false,
                        isPreparingModel = false,
                        aiStatusMessage = message,
                        messages = listOf(ChatMessage("ai", message, false))
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(isPreparingModel = true, aiStatusMessage = status.toUserMessage()) }
            aiClient.prepare().collect { step ->
                when (step) {
                    is AiPreparation.Downloading -> _uiState.update {
                        it.copy(isAiAvailable = false, aiStatusMessage = step.toUserMessage())
                    }
                    AiPreparation.Ready -> {
                        _uiState.update {
                            it.copy(isAiAvailable = true, isPreparingModel = false, aiStatusMessage = null)
                        }
                        syncHevyDataThenGreet()
                    }
                    is AiPreparation.Failed -> {
                        val message = step.error.toUserMessage()
                        _uiState.update {
                            it.copy(
                                isAiAvailable = false,
                                isPreparingModel = false,
                                aiStatusMessage = message,
                                messages = listOf(ChatMessage("ai", message, false))
                            )
                        }
                    }
                }
            }
        }
    }

    private fun syncHevyDataThenGreet() {
        viewModelScope.launch {
            if (apiKeyManager.hasApiKey()) {
                _uiState.update {
                    it.copy(
                        isSyncingHevyData = true,
                        aiStatusMessage = "Syncing your Hevy workouts…"
                    )
                }
                val syncJob = async {
                    when (val result = hevySyncSource.syncAll()) {
                        is Result.Success -> syncCompleteListener.onSyncComplete()
                        is Result.Error ->
                            AppLogger.w(
                                "Hevy sync before AI chat failed: ${result.error.message}",
                                tag = TAG
                            )
                    }
                }
                syncJob.await()
                _uiState.update { it.copy(isSyncingHevyData = false, aiStatusMessage = null) }
            }
            loadDynamicContextAndGreeting()
        }
    }

    /** Rebuild Hevy context; pass [userQuery] to fetch live exercise history for that question. */
    private suspend fun refreshHevyContext(userQuery: String? = null): AiContextSnapshot {
        return buildAiContextUseCase(userQuery)
    }

    private suspend fun loadDynamicContextAndGreeting() {
        _uiState.update { it.copy(isTyping = true) }

        val snapshot = try {
            refreshHevyContext()
        } catch (e: Exception) {
            AppLogger.e("Failed to build AI context", e, TAG)
            _uiState.update { it.copy(isTyping = false) }
            return@loadDynamicContextAndGreeting
        }

        systemContext = snapshot.text
        _uiState.update {
            it.copy(
                hasHevyData = snapshot.hasWorkoutData,
                hevyWorkoutCount = snapshot.workoutCount,
                usesLiveExerciseHistory = snapshot.usesLiveExerciseHistory,
                isOfflineAi = true
            )
        }

        val greetingPrompt = when {
            snapshot.hasWorkoutData ->
                "Greet the user by name in 2 sentences and mention one specific thing from their recent training."
            !snapshot.hasApiKey ->
                "Greet the user in 2 sentences. Say that adding a Hevy API key in Settings lets you coach from their workouts."
            else ->
                "Greet the user in 2 sentences. Say that no Hevy workouts have synced yet and suggest syncing from Settings."
        }

        val result = aiClient.generate(AiPrompt(text = greetingPrompt, task = AiTask.CHAT, context = snapshot.text))
        _uiState.update { it.copy(isTyping = false) }

        if (result is Result.Success) {
            addMessage(ChatMessage("ai", result.data, false))
        } else {
            val fallback = when {
                snapshot.hasWorkoutData -> "Hello! I've loaded your Hevy training data. What would you like to work on?"
                !snapshot.hasApiKey -> "Hello! Connect your Hevy API key in Settings so I can personalize advice to your workouts."
                else -> "Hello! Sync your Hevy workouts from Settings, then I can coach you using your real training history."
            }
            addMessage(ChatMessage("ai", fallback, false))
        }
    }

    fun sendMessage(text: String) {
        if (text.isBlank() || !_uiState.value.isAiAvailable) return

        addMessage(ChatMessage("user", text, true))
        _uiState.update { it.copy(isTyping = true, error = null) }

        viewModelScope.launch {
            val snapshot = try {
                refreshHevyContext(userQuery = text)
            } catch (e: Exception) {
                AppLogger.e("Failed to refresh context", e, TAG)
                null
            }

            snapshot?.let { snap ->
                systemContext = snap.text
                _uiState.update {
                    it.copy(
                        hasHevyData = snap.hasWorkoutData,
                        hevyWorkoutCount = snap.workoutCount,
                        usesLiveExerciseHistory = snap.usesLiveExerciseHistory
                    )
                }
            }

            // Every message before the one just sent; the new one goes in as the prompt.
            val history = _uiState.value.messages.dropLast(1).map { msg ->
                AiTurn(if (msg.sender == "user") AiTurn.Role.USER else AiTurn.Role.MODEL, msg.text)
            }
            val prompt = AiPrompt(text = text, task = AiTask.CHAT, context = systemContext, history = history)

            var currentMessageStarted = false
            val fullResponseBuilder = StringBuilder()

            try {
                aiClient.generateStream(prompt).collect { chunk ->
                    fullResponseBuilder.append(chunk)
                    val currentText = fullResponseBuilder.toString()

                    if (!currentMessageStarted) {
                        _uiState.update { it.copy(isTyping = false) }
                        addMessage(ChatMessage("ai", currentText, false))
                        currentMessageStarted = true
                    } else {
                        updateLastMessage(currentText)
                    }
                }
            } catch (e: AiGenerationException) {
                _uiState.update { it.copy(isTyping = false, error = e.error.toUserMessage()) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLogger.e("Failed to generate stream response", e, TAG)
                _uiState.update { it.copy(isTyping = false, error = e.message) }
                if (!currentMessageStarted) {
                    addMessage(
                        ChatMessage("ai", "I'm having trouble thinking right now. Please try again.", false)
                    )
                }
            } finally {
                _uiState.update { it.copy(isTyping = false) }
            }
        }
    }

    fun refreshHevySync() {
        viewModelScope.launch {
            if (!apiKeyManager.hasApiKey()) return@launch
            _uiState.update { it.copy(isSyncingHevyData = true) }
            syncScheduler.syncNow()
            when (val result = hevySyncSource.syncAll()) {
                is Result.Success -> syncCompleteListener.onSyncComplete()
                is Result.Error ->
                    AppLogger.e(
                        "Manual Hevy sync failed: ${result.error.message}",
                        tag = TAG
                    )
            }
            val snapshot = refreshHevyContext()
            systemContext = snapshot.text
            _uiState.update {
                it.copy(
                    isSyncingHevyData = false,
                    hasHevyData = snapshot.hasWorkoutData,
                    hevyWorkoutCount = snapshot.workoutCount,
                    usesLiveExerciseHistory = snapshot.usesLiveExerciseHistory
                )
            }
        }
    }

    private fun updateLastMessage(newText: String) {
        _uiState.update { state ->
            val currentList = state.messages.toMutableList()
            if (currentList.isNotEmpty() && currentList.last().sender == "ai") {
                currentList[currentList.lastIndex] = currentList.last().copy(text = newText)
                state.copy(messages = currentList)
            } else {
                state
            }
        }
    }

    private fun addMessage(message: ChatMessage) {
        _uiState.update { state ->
            state.copy(messages = state.messages + message)
        }
    }

    private fun AiFeatureStatus.toUserMessage(): String = when (this) {
        AiFeatureStatus.Ready -> "Preparing on-device AI…"
        AiFeatureStatus.Downloadable -> "Gemini Nano can be downloaded for offline coaching. Preparing model…"
        AiFeatureStatus.Downloading -> "Gemini Nano is downloading. This may take a few minutes on first use."
        AiFeatureStatus.Unavailable ->
            "On-device AI isn't available on this device. Test on a supported physical phone with Gemini Nano (AICore). Debug builds can enable stub responses under Settings → Debug AI UI stubs — that does not validate real Nano."
    }

    private fun AiPreparation.Downloading.toUserMessage(): String {
        val percent = fraction?.let { " ${(it * 100).toInt()}%" }.orEmpty()
        return "Downloading Gemini Nano$percent. This happens once and can take a few minutes."
    }

    private fun ApiError.toUserMessage(): String {
        val reason = (this as? ApiError.OnDeviceAi)?.reason ?: return message
        return when (reason) {
            ApiError.OnDeviceAi.Reason.UNSUPPORTED -> AiFeatureStatus.Unavailable.toUserMessage()
            ApiError.OnDeviceAi.Reason.NOT_DOWNLOADED,
            ApiError.OnDeviceAi.Reason.DOWNLOADING -> AiFeatureStatus.Downloading.toUserMessage()
            ApiError.OnDeviceAi.Reason.NOT_ENOUGH_STORAGE -> "Gemini Nano needs more free storage to download."
            ApiError.OnDeviceAi.Reason.NEEDS_SYSTEM_UPDATE -> "Update Android and Google system services to use Gemini Nano."
            ApiError.OnDeviceAi.Reason.BUSY -> "On-device AI is busy with another request. Try again in a moment."
            ApiError.OnDeviceAi.Reason.QUOTA_EXCEEDED -> "On-device AI has hit its battery limit for now. Try again later."
            ApiError.OnDeviceAi.Reason.BACKGROUND_BLOCKED -> "Keep FlexInsight open while the coach replies."
            ApiError.OnDeviceAi.Reason.REQUEST_TOO_LARGE -> "That conversation is too long for on-device AI. Start a shorter question."
            ApiError.OnDeviceAi.Reason.EMPTY_RESPONSE,
            ApiError.OnDeviceAi.Reason.FAILED -> "The coach couldn't answer that. Try again."
        }
    }

    companion object {
        private const val TAG = "AITrainerViewModel"
    }
}
