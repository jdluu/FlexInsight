package com.jdluu.flexinsight.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for creating a routine via POST /v1/routines.
 * Wraps the routine data in a top-level "routine" key as required by the Hevy API.
 */
@Serializable
data class CreateRoutineRequest(
    @SerialName("routine")
    val routine: CreateRoutineBody
)

/**
 * Inner routine body containing the routine details.
 *
 * @param title The display name for the routine.
 * @param folderId Optional folder ID to organize the routine.
 * @param exercises The list of exercises with target sets.
 */
@Serializable
data class CreateRoutineBody(
    @SerialName("title")
    val title: String,
    @SerialName("folder_id")
    val folderId: Int? = null,
    @SerialName("exercises")
    val exercises: List<CreateRoutineExercise>
)

/**
 * An exercise entry within a routine creation request.
 *
 * @param exerciseTemplateId The Hevy exercise template ID.
 * @param sets The target sets for this exercise.
 */
@Serializable
data class CreateRoutineExercise(
    @SerialName("exercise_template_id")
    val exerciseTemplateId: String,
    @SerialName("sets")
    val sets: List<CreateRoutineSet>
)

/**
 * A single set within a routine exercise.
 *
 * @param type The set type (e.g., "normal", "warmup", "dropset").
 * @param weightKg Target weight in kilograms.
 * @param reps Target repetitions.
 */
@Serializable
data class CreateRoutineSet(
    @SerialName("type")
    val type: String = "normal",
    @SerialName("weight_kg")
    val weightKg: Double? = null,
    @SerialName("reps")
    val reps: Int? = null
)

