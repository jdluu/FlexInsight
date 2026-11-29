package com.jdluu.flexinsight.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * API response model for Exercise
 */
@Serializable
data class ExerciseResponse(
    @SerialName("index")
    val index: Int? = null,
    @SerialName("title")
    val title: String,
    @SerialName("exercise_template_id")
    val exerciseTemplateId: String? = null,
    @SerialName("notes")
    val notes: String? = null,
    @SerialName("rest_seconds")
    val restSeconds: Int? = null,
    @SerialName("sets")
    val sets: List<SetResponse>? = null
)

/**
 * Exercise template API response
 */
@Serializable
data class ExerciseTemplateResponse(
    @SerialName("id")
    val id: String,
    @SerialName("title")
    val title: String,
    /** Hevy's `primary_muscle_group`, e.g. "quadriceps" or "upper_back". */
    @SerialName("primary_muscle_group")
    val muscleGroup: String? = null
)

/**
 * Paginated response wrapper for exercise templates
 */
@Serializable
data class PaginatedExerciseTemplatesResponse(
    @SerialName("page")
    val page: Int,
    @SerialName("page_count")
    val pageCount: Int,
    @SerialName("exercise_templates")
    val exerciseTemplates: List<ExerciseTemplateResponse>? = null
)
