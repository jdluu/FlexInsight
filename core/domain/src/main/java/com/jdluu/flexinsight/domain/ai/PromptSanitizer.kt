package com.jdluu.flexinsight.domain.ai

/**
 * Sanitizes untrusted user/remote text before interpolation into on-device AI prompts.
 */
object PromptSanitizer {
    const val DEFAULT_MAX_FIELD_LENGTH = 100
    const val MAX_DISPLAY_NAME_LENGTH = 60

    private val TRAINING_DATA_TAG = Regex("</?\\s*training_data\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val CONTROL_AND_NEWLINES = Regex("[\\r\\n\\t\\u0000-\\u001F\\u007F\\u2028\\u2029]+")
    private val HEADING_HASHES = Regex("#+")
    private val MULTI_SPACES = Regex(" {2,}")

    /**
     * Neutralizes an untrusted single-line field (e.g., workout, exercise, routine, or profile
     * name) by stripping `<training_data>` tags, markdown `#` heading prefixes, and control
     * characters/newlines, then capping its length.
     */
    fun sanitizeField(raw: String, maxLength: Int = DEFAULT_MAX_FIELD_LENGTH): String {
        val cleaned = stripTrainingDataTags(raw)
            .replace(CONTROL_AND_NEWLINES, " ")
            .replace(HEADING_HASHES, "")
            .replace(MULTI_SPACES, " ")
            .trim()
        return if (cleaned.length > maxLength) cleaned.take(maxLength).trimEnd() else cleaned
    }

    /**
     * Strips `<training_data>` and `</training_data>` boundary tags from multi-line prompt
     * sections without removing legitimate line breaks.
     */
    fun sanitizeTagInjection(raw: String): String = stripTrainingDataTags(raw)

    private fun stripTrainingDataTags(raw: String): String {
        var current = raw
        while (true) {
            val next = current.replace(TRAINING_DATA_TAG, "")
            if (next == current) return next
            current = next
        }
    }
}
