package com.jdluu.flexinsight.domain.model

/**
 * Post-session delta summary comparing the latest non-deleted workout against prior sessions
 * and checking 7-day primary muscle-group coverage.
 */
data class LastSessionDelta(
    val workoutId: String,
    val workoutTitle: String,
    val prCount: Int,
    val topPrNames: List<String>,
    val improvedCount: Int,
    val stalledLifts: List<String>,
    val underTrainedMuscles: List<MuscleGroup>
)
