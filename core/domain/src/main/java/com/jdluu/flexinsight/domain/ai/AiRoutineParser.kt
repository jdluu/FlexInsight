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
 * Turns an AI workout plan into a Hevy routine draft, keeping only exercises that match one of
 * the user's Hevy exercise templates.
 */
object AiRoutineParser {

    fun toDraft(plan: AiWorkoutPlan, title: String, templateIdResolver: (String) -> String?): RoutineParseResult {
        val exercises = mutableListOf<CreateRoutineExerciseDraft>()
        val matched = mutableListOf<String>()
        val unmatched = mutableListOf<String>()

        for (planned in plan.exercises) {
            val templateId = templateIdResolver(planned.name)
            if (templateId == null) {
                unmatched.add(planned.name)
                continue
            }
            matched.add(planned.name)
            val safeSets = planned.sets.coerceAtLeast(1)
            val safeReps = planned.reps.coerceAtLeast(1)
            exercises.add(
                CreateRoutineExerciseDraft(
                    exerciseTemplateId = templateId,
                    sets = (1..safeSets).map {
                        CreateRoutineSetDraft(type = "normal", weightKg = null, reps = safeReps)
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

    /** [toDraft] for a plan written as text, one "Name - sets x reps" line per exercise. */
    fun parse(planText: String, title: String, templateIdResolver: (String) -> String?): RoutineParseResult =
        toDraft(AiWorkoutPlan.parse(planText), title, templateIdResolver)
}
