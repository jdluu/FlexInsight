package com.jdluu.flexinsight.domain.ai

/**
 * Fits an [AiPrompt] under the model's input token limit.
 *
 * Gemini Nano rejects input over its limit (about 4,000 tokens). Characters are a poor proxy for
 * tokens, so the caller counts with the model's own tokenizer through [countTokens]. Fitting drops
 * the oldest conversation turns first, two at a time so a question never loses its answer, then
 * shortens the context. The question itself is never cut.
 */
object PromptBudget {

    /** The share of the context kept on each shortening pass beyond the measured overshoot. */
    private const val CONTEXT_SAFETY = 0.9

    private const val MAX_CONTEXT_PASSES = 3

    const val MAX_USER_MESSAGE_CHARS = 2_000

    const val TRUNCATION_MARK = "\n[older data left out to fit the on-device limit]"

    /** Returns the fitted prompt, or null when even the bare question does not fit. */
    suspend fun fit(
        prompt: AiPrompt,
        tokenLimit: Int,
        countTokens: suspend (AiPrompt) -> Int
    ): AiPrompt? {
        var current = if (prompt.text.length > MAX_USER_MESSAGE_CHARS) {
            prompt.copy(text = prompt.text.take(MAX_USER_MESSAGE_CHARS))
        } else {
            prompt
        }
        var tokens = countTokens(current)
        if (tokens <= tokenLimit) return current

        while (current.history.isNotEmpty() && tokens > tokenLimit) {
            current = current.copy(history = current.history.drop(2))
            tokens = countTokens(current)
        }
        if (tokens <= tokenLimit) return current

        val fullContext = current.context ?: return null
        var keptChars = fullContext.length
        repeat(MAX_CONTEXT_PASSES) {
            // Shrink by the measured overshoot, with margin, leaving room for the note.
            keptChars = (keptChars * (tokenLimit.toDouble() / tokens) * CONTEXT_SAFETY).toInt() -
                TRUNCATION_MARK.length
            current = if (keptChars <= 0) {
                current.copy(context = null)
            } else {
                current.copy(context = fullContext.take(keptChars) + TRUNCATION_MARK)
            }
            tokens = countTokens(current)
            if (tokens <= tokenLimit) return current
            if (current.context == null) return null
        }
        return null
    }
}
