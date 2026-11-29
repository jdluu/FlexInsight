package com.jdluu.flexinsight.fakes

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.AiGenerationException
import com.jdluu.flexinsight.domain.ai.AiPreparation
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Scriptable [FlexAIClient] double for AI Trainer view-model tests.
 * Unlike [FakeFlexAIClient], supports streaming chunks, preparation steps and readiness.
 */
class FakeAiClient : FlexAIClient {

    var featureStatus: AiFeatureStatus = AiFeatureStatus.Ready
    var modelName: String? = null

    /** What [prepare] emits, in order; the last one is the outcome. */
    var preparation: List<AiPreparation> = listOf(AiPreparation.Ready)
    var generateResponseResult: Result<String> = Result.Success("Hello!")

    /** Chunks emitted by [generateStream]. */
    var streamChunks: List<String> = listOf("Hi", " there")

    /** When set, the stream fails with this after emitting [streamChunks]. */
    var streamFailure: ApiError? = null

    /** When set, the stream throws this unexpected exception instead of emitting. */
    var streamError: Exception? = null

    var prepareCalls = 0
    val prompts = mutableListOf<AiPrompt>()
    val streamPrompts = mutableListOf<AiPrompt>()

    override suspend fun getFeatureStatus(): AiFeatureStatus = featureStatus

    override val status: Flow<AiFeatureStatus> get() = flow { emit(featureStatus) }

    override suspend fun modelName(): String? = modelName

    override fun prepare(): Flow<AiPreparation> = flow {
        prepareCalls++
        preparation.forEach { emit(it) }
        if (preparation.lastOrNull() == AiPreparation.Ready) featureStatus = AiFeatureStatus.Ready
    }

    override suspend fun generate(prompt: AiPrompt): Result<String> {
        prompts += prompt
        return generateResponseResult
    }

    var planResult: Result<AiWorkoutPlan> = Result.Success(AiWorkoutPlan(emptyList()))

    override suspend fun generatePlan(prompt: AiPrompt): Result<AiWorkoutPlan> {
        prompts += prompt
        return planResult
    }

    override fun generateStream(prompt: AiPrompt): Flow<String> = flow {
        streamPrompts += prompt
        streamError?.let { throw it }
        streamChunks.forEach { emit(it) }
        streamFailure?.let { throw AiGenerationException(it) }
    }
}
