package com.jdluu.flexinsight.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Routine exercise API response
 */
@Serializable
data class RoutineExerciseResponse(
    @SerialName("exercise_template_id")
    val templateId: String,
    @SerialName("title")
    val title: String? = null
)

/**
 * Routine API response model
 */
@Serializable
data class RoutineResponse(
    @SerialName("id")
    val id: String,
    /** Hevy calls the routine's name "title"; there is no separate name or count field. */
    @SerialName("title")
    val name: String? = null,
    @SerialName("folder_id")
    val folderId: Int? = null,
    @SerialName("exercises")
    val exercises: List<RoutineExerciseResponse>? = null
)

/**
 * GET /v1/routines/{id} wraps the routine in a "routine" field, unlike the list endpoint.
 */
@Serializable
data class RoutineDetailResponse(
    @SerialName("routine")
    val routine: RoutineResponse? = null
)

/**
 * Paginated response wrapper for routines
 */
@Serializable
data class PaginatedRoutineResponse(
    @SerialName("page")
    val page: Int,
    @SerialName("page_count")
    val pageCount: Int,
    @SerialName("routines")
    val routines: List<RoutineResponse>? = null
)
