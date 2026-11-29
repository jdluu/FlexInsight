package com.jdluu.flexinsight.data.model

import com.google.gson.annotations.SerializedName

/**
 * Routine exercise API response
 */
data class RoutineExerciseResponse(
    @SerializedName("exercise_template_id")
    val templateId: String,
    @SerializedName("title")
    val title: String?
)

/**
 * Routine API response model
 */
data class RoutineResponse(
    @SerializedName("id")
    val id: String,
    /** Hevy calls the routine's name "title"; there is no separate name or count field. */
    @SerializedName("title")
    val name: String?,
    @SerializedName("folder_id")
    val folderId: Int? = null,
    @SerializedName("exercises")
    val exercises: List<RoutineExerciseResponse>?
)

/**
 * GET /v1/routines/{id} wraps the routine in a "routine" field, unlike the list endpoint.
 */
data class RoutineDetailResponse(
    @SerializedName("routine")
    val routine: RoutineResponse?
)

/**
 * Paginated response wrapper for routines
 */
data class PaginatedRoutineResponse(
    @SerializedName("page")
    val page: Int,
    @SerializedName("page_count")
    val pageCount: Int,
    @SerializedName("routines")
    val routines: List<RoutineResponse>?
)
