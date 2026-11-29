package com.jdluu.flexinsight.data.model

import com.google.gson.annotations.SerializedName

/**
 * `GET /v1/exercise_history/{exerciseTemplateId}`: every logged set of one exercise, newest
 * workout first, one row per set.
 */
data class ExerciseHistoryResponse(
    @SerializedName("exercise_history")
    val sets: List<ExerciseHistorySetDto>?
)

data class ExerciseHistorySetDto(
    @SerializedName("workout_id")
    val workoutId: String,
    @SerializedName("workout_title")
    val workoutTitle: String?,
    @SerializedName("workout_start_time")
    val workoutStartTime: String,
    @SerializedName("exercise_template_id")
    val exerciseTemplateId: String?,
    @SerializedName("weight_kg")
    val weightKg: Double?,
    @SerializedName("reps")
    val reps: Int?,
    @SerializedName("set_type")
    val setType: String?
)
