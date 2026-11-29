package com.jdluu.flexinsight.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `GET /v1/exercise_history/{exerciseTemplateId}`: every logged set of one exercise, newest
 * workout first, one row per set.
 */
@Serializable
data class ExerciseHistoryResponse(
    @SerialName("exercise_history")
    val sets: List<ExerciseHistorySetDto>? = null
)

@Serializable
data class ExerciseHistorySetDto(
    @SerialName("workout_id")
    val workoutId: String,
    @SerialName("workout_title")
    val workoutTitle: String? = null,
    @SerialName("workout_start_time")
    val workoutStartTime: String,
    @SerialName("exercise_template_id")
    val exerciseTemplateId: String? = null,
    @SerialName("weight_kg")
    val weightKg: Double? = null,
    @SerialName("reps")
    val reps: Int? = null,
    @SerialName("set_type")
    val setType: String? = null
)
