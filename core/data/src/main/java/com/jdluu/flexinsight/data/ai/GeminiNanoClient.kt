package com.jdluu.flexinsight.data.ai

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.ExperimentalGenAiApi
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Content
import com.google.mlkit.genai.prompt.Feature
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.PromptPrefix
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.content
import com.google.mlkit.genai.prompt.generateTypedContentRequest
import com.jdluu.flexinsight.core.dispatchers.DispatcherProvider
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.ApiError.OnDeviceAi.Reason
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.logger.AppLogger
import com.jdluu.flexinsight.data.BuildConfig
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.AiGenerationException
import com.jdluu.flexinsight.domain.ai.AiInstructions
import com.jdluu.flexinsight.domain.ai.AiPreparation
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiTurn
import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.ai.PromptBudget
import com.jdluu.flexinsight.domain.ai.PromptSanitizer
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gemini Nano through the ML Kit GenAI Prompt API and AICore.
 *
 * - Each [AiTask][com.jdluu.flexinsight.domain.ai.AiTask] gets its instruction as a
 *   [SystemInstruction], or, when the request carries a training-data context, as the start of a
 *   fixed [PromptPrefix] that AICore can cache across turns. The ML Kit guide advises against
 *   combining the two.
 * - Conversation turns go in as role-tagged [Content], and [PromptBudget] keeps the request under
 *   the model's token limit using the model's own token counts.
 * - One request runs at a time; BUSY is retried with backoff.
 * - The model is closed when the app leaves the foreground, where AICore blocks inference anyway,
 *   and is created again on the next request.
 *
 * @see <a href="https://developer.android.com/ml-kit/genai/prompt/android">ML Kit Prompt API</a>
 */
@Singleton
class GeminiNanoClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPreferences: UserPreferencesRepository,
    private val dispatcherProvider: DispatcherProvider
) : FlexAIClient {

    private val scope = CoroutineScope(SupervisorJob() + dispatcherProvider.io)
    private val modelLock = Mutex()
    private val inferenceLock = Mutex()

    private var model: GenerativeModel? = null
    private var isWarmedUp = false
    private var tokenLimit: Int? = null
    private var availableFeatures: Set<Int>? = null

    /** The last readiness seen from AICore; null until the first check. */
    private val observedStatus = MutableStateFlow<AiFeatureStatus?>(null)

    /** Downloads in flight; the model is never closed under one, or the download would stop. */
    private val activePreparations = AtomicInteger(0)

    init {
        context.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                    scope.launch { release() }
                }
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        })
    }

    private suspend fun model(): GenerativeModel = modelLock.withLock {
        model ?: Generation.getClient().also { model = it }
    }

    /** Closes the model once no request or download is running. */
    private suspend fun release() {
        if (activePreparations.get() > 0) return
        inferenceLock.withLock {
            modelLock.withLock {
                model?.close()
                model = null
                isWarmedUp = false
            }
        }
    }

    /**
     * Debug builds only: lets the AI screens be exercised on phones without Gemini Nano. Replies
     * are canned text, so this never validates the real model.
     */
    private suspend fun isStubbed(): Boolean = BuildConfig.DEBUG && userPreferences.getForceAiEnable()

    override suspend fun getFeatureStatus(): AiFeatureStatus {
        if (isStubbed()) return AiFeatureStatus.Ready
        return checkStatus()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override val status: Flow<AiFeatureStatus> = userPreferences.forceAiEnableFlow
        .map { BuildConfig.DEBUG && it }
        .distinctUntilChanged()
        .flatMapLatest { stubbed ->
            if (stubbed) {
                flowOf<AiFeatureStatus>(AiFeatureStatus.Ready)
            } else {
                flow<AiFeatureStatus> {
                    if (observedStatus.value == null) checkStatus()
                    emitAll(observedStatus.filterNotNull())
                }
            }
        }
        .distinctUntilChanged()

    /** Reads readiness from AICore and records it for [status]. */
    private suspend fun checkStatus(): AiFeatureStatus = withContext(dispatcherProvider.io) {
        val status = try {
            when (model().checkStatus()) {
                FeatureStatus.AVAILABLE -> AiFeatureStatus.Ready
                FeatureStatus.DOWNLOADABLE -> AiFeatureStatus.Downloadable
                FeatureStatus.DOWNLOADING -> AiFeatureStatus.Downloading
                else -> AiFeatureStatus.Unavailable
            }
        } catch (e: GenAiException) {
            AppLogger.w("checkStatus failed (code ${e.errorCode})", e, TAG)
            AiFeatureStatus.Unavailable
        }
        observedStatus.value = status
        status
    }

    override suspend fun modelName(): String? {
        if (isStubbed()) return null
        return withContext(dispatcherProvider.io) {
            runCatching { model().getBaseModelName() }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    override fun prepare(): Flow<AiPreparation> = channelFlow {
        if (isStubbed()) {
            send(AiPreparation.Ready)
            return@channelFlow
        }
        activePreparations.incrementAndGet()
        try {
            val generativeModel = model()
            when (generativeModel.checkStatus()) {
                FeatureStatus.AVAILABLE -> Unit
                FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> {
                    var total: Long? = null
                    var failure: GenAiException? = null
                    // download() also attaches to a download AICore already started.
                    generativeModel.download().collect { status ->
                        when (status) {
                            is DownloadStatus.DownloadStarted -> {
                                observedStatus.value = AiFeatureStatus.Downloading
                                total = status.bytesToDownload.takeIf { it > 0 }
                                AppLogger.i("Gemini Nano download started (${total ?: "?"} bytes)", TAG)
                                send(AiPreparation.Downloading(0, total))
                            }
                            is DownloadStatus.DownloadProgress ->
                                send(AiPreparation.Downloading(status.totalBytesDownloaded, total))
                            is DownloadStatus.DownloadFailed -> failure = status.e
                            DownloadStatus.DownloadCompleted ->
                                AppLogger.i("Gemini Nano download complete", TAG)
                        }
                    }
                    failure?.let { throw it }
                }
                else -> {
                    send(AiPreparation.Failed(ApiError.OnDeviceAi(Reason.UNSUPPORTED)))
                    return@channelFlow
                }
            }
            warmUp(generativeModel)
            observedStatus.value = AiFeatureStatus.Ready
            send(AiPreparation.Ready)
        } catch (e: GenAiException) {
            AppLogger.e("Gemini Nano prepare failed (code ${e.errorCode})", e, TAG)
            send(AiPreparation.Failed(GenAiErrors.toApiError(e)))
            checkStatus()
        } finally {
            activePreparations.decrementAndGet()
        }
    }.flowOn(dispatcherProvider.io)

    private suspend fun warmUp(generativeModel: GenerativeModel) {
        if (isWarmedUp) return
        generativeModel.warmup()
        isWarmedUp = true
    }

    /** Makes sure the model is on the phone and loaded; null when it is, else the failure. */
    private suspend fun ensureReady(): ApiError? =
        when (val outcome = prepare().last()) {
            AiPreparation.Ready -> null
            is AiPreparation.Failed -> outcome.error
            is AiPreparation.Downloading -> ApiError.OnDeviceAi(Reason.DOWNLOADING)
        }

    override suspend fun generate(prompt: AiPrompt): Result<String> = withContext(dispatcherProvider.io) {
        if (isStubbed()) return@withContext Result.Success(stubReply(prompt))
        ensureReady()?.let { return@withContext Result.Error(it) }

        try {
            inferenceLock.withLock {
                val generativeModel = model()
                val request = buildFittedRequest(generativeModel, prompt)
                    ?: return@withLock Result.Error(ApiError.OnDeviceAi(Reason.REQUEST_TOO_LARGE))
                val text = retryWhileBusy { generativeModel.generateContent(request) }
                    .candidates.firstOrNull()?.text?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    Result.Success(text)
                } else {
                    Result.Error(ApiError.OnDeviceAi(Reason.EMPTY_RESPONSE))
                }
            }
        } catch (e: GenAiException) {
            AppLogger.e("generateContent failed (code ${e.errorCode})", e, TAG)
            Result.Error(GenAiErrors.toApiError(e))
        }
    }

    // Structured output (Feature.STRUCTURED_OUTPUT, generateTypedContentRequest) is marked
    // @ExperimentalGenAiApi in genai-prompt 1.0.0 GA; fallback to plain-text parsing remains below.
    @OptIn(ExperimentalGenAiApi::class)
    override suspend fun generatePlan(prompt: AiPrompt): Result<AiWorkoutPlan> = withContext(dispatcherProvider.io) {
        if (isStubbed()) return@withContext Result.Success(AiWorkoutPlan.parse(stubReply(prompt)))
        ensureReady()?.let { return@withContext Result.Error(it) }

        try {
            inferenceLock.withLock {
                val generativeModel = model()
                val request = buildFittedRequest(generativeModel, prompt)
                    ?: return@withLock Result.Error(ApiError.OnDeviceAi(Reason.REQUEST_TOO_LARGE))
                val structured = hasFeature(generativeModel, Feature.STRUCTURED_OUTPUT)

                val plan = if (structured) {
                    val candidate = retryWhileBusy {
                        generativeModel.generateContent(generateTypedContentRequest(request, GeneratedPlan::class))
                    }.candidates.firstOrNull()
                    if (candidate?.response == null) {
                        AppLogger.w("Structured plan came back empty (finish reason ${candidate?.finishReason})", tag = TAG)
                    }
                    candidate?.response?.toDomain()
                } else {
                    retryWhileBusy { generativeModel.generateContent(request) }
                        .candidates.firstOrNull()?.text?.let(AiWorkoutPlan::parse)
                }

                if (plan != null && plan.exercises.isNotEmpty()) {
                    Result.Success(plan)
                } else {
                    Result.Error(ApiError.OnDeviceAi(Reason.EMPTY_RESPONSE))
                }
            }
        } catch (e: GenAiException) {
            AppLogger.e("Plan generation failed (code ${e.errorCode})", e, TAG)
            Result.Error(GenAiErrors.toApiError(e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            AppLogger.e("Plan generation failed unexpectedly (${e::class.simpleName})", tag = TAG)
            Result.Error(ApiError.OnDeviceAi(Reason.FAILED, errorCause = e))
        }
    }

    override fun generateStream(prompt: AiPrompt): Flow<String> = flow {
        if (isStubbed()) {
            emit(stubReply(prompt))
            return@flow
        }
        ensureReady()?.let { throw AiGenerationException(it) }

        try {
            inferenceLock.withLock {
                val generativeModel = model()
                val request = buildFittedRequest(generativeModel, prompt)
                    ?: throw AiGenerationException(ApiError.OnDeviceAi(Reason.REQUEST_TOO_LARGE))
                var emitted = false
                retryWhileBusy {
                    // Only a stream that has not produced text yet is safe to start again.
                    if (emitted) return@retryWhileBusy
                    generativeModel.generateContentStream(request).collect { chunk ->
                        val text = chunk.candidates.firstOrNull()?.text
                        if (!text.isNullOrEmpty()) {
                            emitted = true
                            emit(text)
                        }
                    }
                }
                if (!emitted) throw AiGenerationException(ApiError.OnDeviceAi(Reason.EMPTY_RESPONSE))
            }
        } catch (e: GenAiException) {
            AppLogger.e("generateContentStream failed (code ${e.errorCode})", e, TAG)
            throw AiGenerationException(GenAiErrors.toApiError(e))
        }
    }.flowOn(dispatcherProvider.io)

    private suspend fun hasFeature(generativeModel: GenerativeModel, feature: Int): Boolean {
        val features = availableFeatures
            ?: runCatching { generativeModel.getAvailableFeatures().toSet() }
                .getOrDefault(emptySet())
                .also { availableFeatures = it }
        return feature in features
    }

    private suspend fun buildFittedRequest(generativeModel: GenerativeModel, prompt: AiPrompt): GenerateContentRequest? {
        val useSystemInstruction = hasFeature(generativeModel, Feature.SYSTEM_PROMPT)
        val limit = tokenLimit
            ?: runCatching { generativeModel.getTokenLimit() }.getOrNull()?.takeIf { it > 0 }
                .let { it ?: DEFAULT_TOKEN_LIMIT }
                .also { tokenLimit = it }

        val fitted = PromptBudget.fit(prompt, limit) { candidate ->
            // A token covers at least one character, so a prompt shorter than the limit in
            // characters fits without the IPC round trip of counting.
            if (candidate.totalChars() < limit) {
                0
            } else {
                generativeModel.countTokens(buildRequest(candidate, useSystemInstruction)).totalTokens
            }
        } ?: return null
        if (fitted !== prompt) {
            AppLogger.d(
                "Prompt fitted to $limit tokens: ${prompt.history.size - fitted.history.size} turns dropped, " +
                    "context ${prompt.context?.length ?: 0} -> ${fitted.context?.length ?: 0} chars",
                TAG
            )
        }
        return buildRequest(fitted, useSystemInstruction)
    }

    // PromptPrefix on GenerateContentRequest.Builder is marked @ExperimentalGenAiApi in
    // genai-prompt 1.0.0 GA and is used to cache fixed training-data context across turns.
    @OptIn(ExperimentalGenAiApi::class)
    private fun buildRequest(prompt: AiPrompt, useSystemInstruction: Boolean): GenerateContentRequest {
        val instruction = AiInstructions.forTask(prompt.task)
        val safeContext = prompt.context?.let { PromptSanitizer.sanitizeTagInjection(it) }
        val safePromptText = PromptSanitizer.sanitizeTagInjection(prompt.text)
        val contents = prompt.history.map { turn ->
            content(if (turn.role == AiTurn.Role.USER) Content.Role.USER else Content.Role.MODEL) {
                text(PromptSanitizer.sanitizeTagInjection(turn.text))
            }
        } + content(Content.Role.USER) {
            text(
                if (safeContext == null && !useSystemInstruction) {
                    "## Instructions\n$instruction\n\n## Request\n$safePromptText"
                } else {
                    safePromptText
                }
            )
        }

        return GenerateContentRequest.Builder(contents).apply {
            if (safeContext != null) {
                promptPrefix = PromptPrefix(
                    "## Instructions\n$instruction\n\n## Training data\n<training_data>\n$safeContext\n</training_data>\n\n"
                )
            } else if (useSystemInstruction) {
                systemInstruction = SystemInstruction(instruction)
            }
            temperature = prompt.task.temperature
            maxOutputTokens = prompt.task.maxOutputTokens
        }.build()
    }

    private fun AiPrompt.totalChars(): Int =
        text.length + (context?.length ?: 0) + history.sumOf { it.text.length } + PREFIX_OVERHEAD_CHARS

    private fun stubReply(prompt: AiPrompt): String = when (prompt.task) {
        AiTask.PLAN ->
            "1. Barbell Bench Press - 3 x 8\n2. Pull Up - 3 x 8\n3. Squat (Barbell) - 3 x 5"
        else -> "Debug stub reply: Gemini Nano did not run. Turn off Debug AI UI stubs to use the real model."
    }

    private companion object {
        const val TAG = "GeminiNanoClient"

        /** Gemini Nano's documented input limit, used when AICore does not report one. */
        const val DEFAULT_TOKEN_LIMIT = 4000

        const val PREFIX_OVERHEAD_CHARS = 400
    }
}
