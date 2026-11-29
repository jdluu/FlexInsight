package com.jdluu.flexinsight.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * API response model for Set
 */
@Serializable
data class SetResponse(
    @SerialName("index")
    val index: Int,
    @SerialName("type")
    val type: String? = null,
    @SerialName("weight_kg")
    val weightKg: Double? = null,
    @SerialName("reps")
    val reps: Int? = null,
    @SerialName("rpe")
    val rpe: Double? = null,
    @SerialName("distance_meters")
    val distanceMeters: Double? = null,
    @SerialName("duration_seconds")
    val durationSeconds: Int? = null,
    @SerialName("custom_metric")
    val customMetric: Double? = null,
    @SerialName("personal_record")
    val personalRecord: Boolean? = false
)
