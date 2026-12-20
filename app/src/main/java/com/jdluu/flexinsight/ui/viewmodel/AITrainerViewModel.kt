package com.jdluu.flexinsight.ui.viewmodel

import kotlinx.coroutines.flow.first
import com.jdluu.flexinsight.domain.sync.isSyncStale
import com.jdluu.flexinsight.domain.sync.SyncStatusRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.ApiError.OnDeviceAi.Reason
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.logger.AppLogger
import com.jdluu.flexinsight.domain.ai.AiContextSnapshot
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.AiGenerationException
import com.jdluu.flexinsight.domain.ai.AiPreparation
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiTurn
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.ai.PromptBudget
import com.jdluu.flexinsight.domain.preferences.ApiKeyStatusSource
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import com.jdluu.flexinsight.domain.usecase.BuildAiContextUseCase
import com.jdluu.flexinsight.ui.common.UiText
import com.jdluu.flexinsight.ui.screens.aitrainer.parts.ChatMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AITrainerUiState(
    /** Only what the user typed and what the model replied; notices live in [notice] and [error]. */
    val messages: List<ChatMessage> = emptyList(),
    val isTyping: Boolean = false,
    /** True once the model is loaded and a question can be sent. */
    val isAiAvailable: Boolean = false,
    val isPreparingModel: Boolean = false,
    /** 0..1 while Gemini Nano downloads with a known size, else null. */
    val downloadProgress: Float? = null,
    /** Why the coach is not ready, or what it is doing before it is. */
    val notice: UiText? = null,
    /** The last request that failed, shown until the next one is sent. */
    val error: UiText? = null,
    val modelName: String? = null,
    val isSyncingHevyData: Boolean = false,
    val hasHevyData: Boolean = false,
    val hevyWorkoutCount: Int = 0,
    val usesLiveExerciseHistory: Boolean = false
)

@HiltViewModel
class AITrainerViewModel @Inject constructor(
    private val aiClient: FlexAIClient,
    private val buildAiContextUseCase: BuildAiContextUseCase,
    private val hevySyncSource: HevySyncSource,
    private val apiKeyManager: ApiKeyStatusSource,
    private val syncCompleteListener: SyncCompleteListener,
    private val workoutQueryRepository: WorkoutQueryRepository,
    private val syncStatusRepository: SyncStatusRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AITrainerUiState())
    val uiState: StateFlow<AITrainerUiState> = _uiState.asStateFlow()

    /** The training data sent as cached context; rebuilt only after a sync. */
    private var trainingContext: String? = null
    private var isSendingMessage = false

    init {
        // The header reports synced Hevy data whether or not this phone can run the model.
        viewModelScope.launch {
            workoutQueryRepository.getWorkoutCount().collect { count ->
                _uiState.update { it.copy(hevyWorkoutCount = count, hasHevyData = count > 0) }
            }
        }
        prepareModel()
    }

    private fun prepareModel() {
        viewModelScope.launch {
            val status = aiClient.getFeatureStatus()
            if (status == AiFeatureStatus.Unavailable) {
                _uiState.update { it.copy(notice = UiText.Resource(R.string.coach_unavailable)) }
                return@launch
            }

            _uiState.update {
                it.copy(isPreparingModel = true, notice = UiText.Resource(R.string.coach_preparing))
            }
            aiClient.prepare().collect { step ->
                when (step) {
                    is AiPreparation.Downloading -> _uiState.update {
                        it.copy(
                            downloadProgress = step.fraction,
                            notice = step.fraction?.let { fraction ->
                                UiText.Resource(R.string.coach_downloading_percent, listOf((fraction * 100).toInt()))
                            } ?: UiText.Resource(R.string.coach_downloading)
                        )
                    }
                    AiPreparation.Ready -> {
                        val modelName = aiClient.modelName()
                        _uiState.update {
                            it.copy(
                                isAiAvailable = true,
                                isPreparingModel = false,
                                downloadProgress = null,
                                notice = null,
                                modelName = modelName
                            )
                        }
                        syncThenGreet()
                    }
                    is AiPreparation.Failed -> _uiState.update {
                        it.copy(
                            isPreparingModel = false,
                            downloadProgress = null,
                            notice = step.error.toUiText()
                        )
                    }
                }
            }
        }
    }

    private suspend fun syncThenGreet() {
        // The app syncs on launch and in the background; only sync again when that is not recent,
        // so the greeting does not wait on Hevy every time the tab opens.
        val stale = isSyncStale(
            lastSyncAt = syncStatusRepository.lastSyncAtFlow.first(),
            now = System.currentTimeMillis(),
            maxAgeMillis = FRESH_SYNC_MILLIS
        )
        if (stale && apiKeyManager.hasApiKey()) {
            _uiState.update { it.copy(isSyncingHevyData = true) }
            syncHevy()
            _uiState.update { it.copy(isSyncingHevyData = false) }
        }
        greet()
    }

    private suspend fun syncHevy() {
        when (val result = hevySyncSource.syncAll()) {
            is Result.Success -> syncCompleteListener.onSyncComplete()
            is Result.Error -> AppLogger.w("Hevy sync for the coach failed: ${result.error.message}", tag = TAG)
        }
    }

    private suspend fun loadContext(userQuery: String? = null): AiContextSnapshot? {
        val snapshot = try {
            buildAiContextUseCase(userQuery)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("Failed to build AI context", e, TAG)
            return null
        }
        trainingContext = snapshot.text
        _uiState.update {
            it.copy(
                hasHevyData = snapshot.hasWorkoutData,
                hevyWorkoutCount = snapshot.workoutCount,
                usesLiveExerciseHistory = snapshot.usesLiveExerciseHistory
            )
        }
        return snapshot
    }

    private suspend fun greet() {
        _uiState.update { it.copy(isTyping = true) }
        val snapshot = loadContext()
        if (snapshot == null) {
            _uiState.update { it.copy(isTyping = false) }
            return
        }

        val greetingPrompt = when {
            snapshot.hasWorkoutData ->
                "Write 2 sentences: greet the user by name and name their latest session, " +
                    "then ask what they want to work on today."
            !snapshot.hasApiKey ->
                "Greet the user in at most 2 sentences. Say that adding a Hevy API key in Settings lets you coach from their workouts."
            else ->
                "Greet the user in at most 2 sentences. Say that no Hevy workouts have synced yet and suggest syncing from Settings."
        }

        val result = aiClient.generate(AiPrompt(text = greetingPrompt, task = AiTask.CHAT, context = snapshot.text))
        _uiState.update { state ->
            when (result) {
                // The greeting opens the chat even when a question was sent while it was being written.
                is Result.Success -> state.copy(
                    isTyping = false,
                    messages = (listOf(ChatMessage(ChatMessage.SENDER_AI, result.data)) + state.messages)
                        .takeLast(MAX_CHAT_HISTORY)
                )
                is Result.Error -> state.copy(isTyping = false, error = result.error.toUiText())
            }
        }
    }

    fun sendMessage(text: String) {
        val question = text.trim().take(PromptBudget.MAX_USER_MESSAGE_CHARS)
        if (question.isEmpty() || !_uiState.value.isAiAvailable || _uiState.value.isTyping || isSendingMessage) return

        // Every message before this one; the new question goes in as the prompt, not a turn.
        val history = _uiState.value.messages.map { msg ->
            AiTurn(if (msg.isUser) AiTurn.Role.USER else AiTurn.Role.MODEL, msg.text)
        }
        isSendingMessage = true
        addMessage(ChatMessage(ChatMessage.SENDER_USER, question))
        _uiState.update { it.copy(isTyping = true, error = null) }

        viewModelScope.launch {
            // Looks up live Hevy history for lifts the question names; the training data stays as is.
            val snapshot = loadContext(userQuery = question)
            val prompt = AiPrompt(
                text = snapshot?.questionContext?.let { "$question\n\n$it" } ?: question,
                task = AiTask.CHAT,
                context = trainingContext,
                history = history
            )

            var replyStarted = false
            val reply = StringBuilder()
            try {
                aiClient.generateStream(prompt).collect { chunk ->
                    reply.append(chunk)
                    if (!replyStarted) {
                        replyStarted = true
                        _uiState.update { it.copy(isTyping = false) }
                        addMessage(ChatMessage(ChatMessage.SENDER_AI, reply.toString()))
                    } else {
                        updateLastMessage(reply.toString())
                    }
                }
            } catch (e: AiGenerationException) {
                _uiState.update { it.copy(error = e.error.toUiText()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("Coach reply failed", e, TAG)
                _uiState.update { it.copy(error = UiText.Resource(R.string.coach_error_failed)) }
            } finally {
                isSendingMessage = false
                _uiState.update { it.copy(isTyping = false) }
            }
        }
    }

    fun refreshHevySync() {
        viewModelScope.launch {
            if (!apiKeyManager.hasApiKey()) return@launch
            _uiState.update { it.copy(isSyncingHevyData = true) }
            syncHevy()
            loadContext()
            _uiState.update { it.copy(isSyncingHevyData = false) }
        }
    }

    private fun updateLastMessage(newText: String) {
        _uiState.update { state ->
            val last = state.messages.lastOrNull()
            if (last != null && !last.isUser) {
                state.copy(messages = state.messages.dropLast(1) + last.copy(text = newText))
            } else {
                state
            }
        }
    }

    private fun addMessage(message: ChatMessage) {
        _uiState.update { it.copy(messages = (it.messages + message).takeLast(MAX_CHAT_HISTORY)) }
    }

    companion object {
        private const val TAG = "AITrainerViewModel"
        private const val FRESH_SYNC_MILLIS = 10 * 60 * 1000L
        const val MAX_CHAT_HISTORY = 100
    }
}

/** What to tell the user when on-device AI could not run a request. */
internal fun ApiError.toUiText(): UiText = UiText.Resource(
    when ((this as? ApiError.OnDeviceAi)?.reason) {
        Reason.UNSUPPORTED -> R.string.coach_unavailable
        Reason.NOT_DOWNLOADED, Reason.DOWNLOADING -> R.string.coach_downloading
        Reason.NOT_ENOUGH_STORAGE -> R.string.coach_error_storage
        Reason.NEEDS_SYSTEM_UPDATE -> R.string.coach_error_system_update
        Reason.BUSY -> R.string.coach_error_busy
        Reason.QUOTA_EXCEEDED -> R.string.coach_error_quota
        Reason.BACKGROUND_BLOCKED -> R.string.coach_error_background
        Reason.REQUEST_TOO_LARGE -> R.string.coach_error_too_long
        Reason.EMPTY_RESPONSE, Reason.FAILED, null -> R.string.coach_error_failed
    }
)
