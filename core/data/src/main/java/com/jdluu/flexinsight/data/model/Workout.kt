package com.jdluu.flexinsight.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * API response model for Workout
 */
@Serializable
data class WorkoutResponse(
    @SerialName("id")
    val id: String,
    @SerialName("title")
    val title: String? = null,
    @SerialName("start_time")
    val startTime: String,
    @SerialName("end_time")
    val endTime: String? = null,
    @SerialName("description")
    val description: String? = null,
    @SerialName("routine_id")
    val routineId: String? = null,
    @SerialName("exercises")
    val exercises: List<ExerciseResponse>? = null
)

/**
 * Paginated response wrapper for workouts
 */
@Serializable
data class PaginatedWorkoutResponse(
    @SerialName("page")
    val page: Int,
    @SerialName("page_count")
    val pageCount: Int,
    @SerialName("workouts")
    val workouts: List<WorkoutResponse>? = null
)

/**
 * Response for workout events endpoint
 */
@Serializable
data class PaginatedWorkoutEventsResponse(
    @SerialName("page")
    val page: Int,
    @SerialName("page_count")
    val pageCount: Int,
    @SerialName("events")
    val events: List<WorkoutEvent>? = null
)

/**
 * Individual workout event (created, updated, or deleted)
 */
@Serializable
data class WorkoutEvent(
    @SerialName("type")
    val type: String,
    @SerialName("workout_id")
    val workoutId: String? = null,
    /** Set on "deleted" events: the id of the workout that was removed. */
    @SerialName("id")
    val id: String? = null,
    /** Set on "updated" events: the complete workout after the change. */
    @SerialName("workout")
    val workout: WorkoutResponse? = null
) {
    /** The workout this event refers to, whichever field Hevy filled in. */
    fun targetWorkoutId(): String? = workout?.id ?: id ?: workoutId
}
