package com.jdluu.flexinsight.domain.ai

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import kotlinx.coroutines.flow.Flow

/**
 * On-device AI: Gemini Nano through the ML Kit GenAI Prompt API and AICore. Nothing is sent to a
 * server for inference.
 */
interface FlexAIClient {

    /** Readiness right now, read from AICore on every call. */
    suspend fun getFeatureStatus(): AiFeatureStatus

    /**
     * Readiness as it changes: the current status first, then every change seen by a status
     * check, a download, or the debug stub setting. Screens that offer AI observe this so they
     * update when the model finishes downloading.
     */
    val status: Flow<AiFeatureStatus>

    /**
     * True when the model is on the phone and requests can run without a download. Screens that
     * generate text on their own, without the user asking, check this first.
     */
    suspend fun isAvailable(): Boolean = getFeatureStatus() == AiFeatureStatus.Ready

    /** The on-device model's name for display, such as a Gemini Nano version, or null. */
    suspend fun modelName(): String?

    /**
     * Downloads the model when needed and loads it, reporting progress. Completes after emitting
     * [AiPreparation.Ready] or [AiPreparation.Failed].
     */
    fun prepare(): Flow<AiPreparation>

    /** Runs [prompt] and returns the whole reply. Prepares the model first when needed. */
    suspend fun generate(prompt: AiPrompt): Result<String>

    /**
     * Plans a workout for [prompt]. Uses structured output where the phone supports it, so sets
     * and reps are numbers; elsewhere the reply is read as one "Name - sets x reps" line each.
     */
    suspend fun generatePlan(prompt: AiPrompt): Result<AiWorkoutPlan>

    /**
     * Streams the reply to [prompt] in pieces as they are generated. A failure ends the flow with
     * [AiGenerationException].
     */
    fun generateStream(prompt: AiPrompt): Flow<String>
}

/** Ends a [FlexAIClient.generateStream] flow that could not finish. */
class AiGenerationException(val error: ApiError) : Exception(error.message, error.cause)
