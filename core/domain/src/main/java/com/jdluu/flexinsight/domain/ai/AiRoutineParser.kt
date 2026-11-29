package com.jdluu.flexinsight.domain.ai

import com.jdluu.flexinsight.domain.model.CreateRoutineDraft
import com.jdluu.flexinsight.domain.model.CreateRoutineExerciseDraft
import com.jdluu.flexinsight.domain.model.CreateRoutineSetDraft

data class RoutineParseResult(
    /** Null when no exercise in the plan matched a Hevy template: there is nothing to save. */
    val draft: CreateRoutineDraft?,
    val matchedExercises: List<String>,
    val unmatchedExercises: List<String>
)

/**
 * Parses AI-generated workout plan text into a domain routine draft.
 * Returns no draft when no line matches a Hevy exercise template.
 */
object AiRoutineParser {

    private val exerciseLineRegex = Regex(
        """(?i)^\s*(?:\d+[\.\)]\s*)?([A-Za-z][A-Za-z0-9\s\-'/]+?)\s*(?:[-:]\s*)?(\d+)\s*[x×]\s*(\d+(?:\.\d+)?)\s*(?:kg|lbs)?""",
        RegexOption.MULTILINE
    )

    fun parse(planText: String, title: String, templateIdResolver: (String) -> String?): RoutineParseResult {
        val exercises = mutableListOf<CreateRoutineExerciseDraft>()
        val matched = mutableListOf<String>()
        val unmatched = mutableListOf<String>()

        for (line in planText.lines()) {
            val match = exerciseLineRegex.find(line.trim()) ?: continue
            val name = match.groupValues[1].trim()
            val sets = match.groupValues[2].toIntOrNull() ?: 1
            val reps = match.groupValues[3].toIntOrNull() ?: 8
            val templateId = templateIdResolver(name)
            if (templateId == null) {
                unmatched.add(name)
                continue
            }

            matched.add(name)
            exercises.add(
                CreateRoutineExerciseDraft(
                    exerciseTemplateId = templateId,
                    sets = (1..sets).map {
                        CreateRoutineSetDraft(type = "normal", weightKg = null, reps = reps)
                    }
                )
            )
        }

        // Never invent an exercise to make the request valid: a routine built on a fake template
        // id would land in the user's Hevy account as junk, or be rejected.
        return RoutineParseResult(
            draft = exercises.takeIf { it.isNotEmpty() }?.let { CreateRoutineDraft(title = title, exercises = it) },
            matchedExercises = matched,
            unmatchedExercises = unmatched.distinct()
        )
    }
}
