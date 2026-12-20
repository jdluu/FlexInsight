package com.jdluu.flexinsight.domain.util

import java.util.Locale

/**
 * Resolves AI-parsed exercise names to Hevy template IDs using a name lookup map (id → title).
 */
object ExerciseTemplateMatcher {
    private const val MIN_TOKEN_LENGTH = 3
    private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")

    fun resolveTemplateId(exerciseName: String, idToName: Map<String, String>): String? {
        val normalized = exerciseName.trim()
        if (normalized.isEmpty() || idToName.isEmpty()) return null

        idToName.entries.firstOrNull { (_, templateName) ->
            templateName.isNotBlank() && templateName.trim().equals(normalized, ignoreCase = true)
        }?.key?.let { return it }

        val queryTokens = tokenize(normalized).filter { it.length >= MIN_TOKEN_LENGTH }.toSet()
        if (queryTokens.isEmpty()) return null

        var bestId: String? = null
        var bestScore = -1.0

        for ((id, templateName) in idToName) {
            if (templateName.isBlank()) continue
            val templateTokens = tokenize(templateName).filter { it.length >= MIN_TOKEN_LENGTH }.toSet()
            if (templateTokens.isEmpty()) continue

            val allQueryInTemplate = queryTokens.all { it in templateTokens }
            val allTemplateInQuery = templateTokens.all { it in queryTokens }
            if (!allQueryInTemplate && !allTemplateInQuery) continue

            val overlap = queryTokens.intersect(templateTokens).size
            val score = overlap.toDouble() / maxOf(queryTokens.size, templateTokens.size)
            if (score > bestScore) {
                bestScore = score
                bestId = id
            }
        }

        return bestId
    }

    private fun tokenize(text: String): List<String> =
        text.lowercase(Locale.ROOT).split(NON_ALPHANUMERIC).filter { it.isNotEmpty() }
}
