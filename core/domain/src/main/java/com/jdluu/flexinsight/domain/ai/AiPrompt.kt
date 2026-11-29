package com.jdluu.flexinsight.domain.ai

/** One earlier message in a conversation with the model. */
data class AiTurn(val role: Role, val text: String) {
    enum class Role { USER, MODEL }
}

/**
 * What a request is for. Each task has its own short instruction ([AiInstructions]) and output
 * limits: short tasks are faster, and on-device inference time grows with output length.
 */
enum class AiTask(val temperature: Float, val maxOutputTokens: Int) {
    /** A one- or two-sentence card on Today, Recovery, History or a workout. */
    INSIGHT(temperature = 0.4f, maxOutputTokens = 160),

    /** A reply in the Coach chat. */
    CHAT(temperature = 0.7f, maxOutputTokens = 512),

    /** A longer written analysis: the exported weekly report, or explaining one workout. */
    REPORT(temperature = 0.5f, maxOutputTokens = 768),

    /** A workout for today, listed exercise by exercise. */
    PLAN(temperature = 0.3f, maxOutputTokens = 512)
}

/**
 * A request for on-device AI.
 *
 * @property text The question or task for this call.
 * @property context Background that stays the same across calls, such as the user's training data.
 *   It is sent as a prompt prefix so AICore can cache it; keep anything that changes per call out.
 * @property history Earlier turns of a conversation, oldest first. The oldest are dropped first
 *   when the request is over the model's input limit.
 */
data class AiPrompt(
    val text: String,
    val task: AiTask = AiTask.INSIGHT,
    val context: String? = null,
    val history: List<AiTurn> = emptyList()
)
