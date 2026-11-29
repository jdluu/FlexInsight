package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.domain.calc.TrainingLoadCalculator
import com.jdluu.flexinsight.domain.health.HealthConnectDataSource
import com.jdluu.flexinsight.domain.health.HealthConnectSnapshot
import com.jdluu.flexinsight.domain.model.TrainingLoadScore
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import javax.inject.Inject

class CalculateTrainingLoadUseCase @Inject constructor(
    private val statsQueryRepository: StatsQueryRepository,
    private val healthConnectDataSource: HealthConnectDataSource
) {
    suspend operator fun invoke(): TrainingLoadScore {
        val stats = runCatching { statsQueryRepository.calculateStats() }.getOrNull()
        val goal = runCatching { statsQueryRepository.getWeeklyGoalProgress() }.getOrNull()
        val health: HealthConnectSnapshot = healthConnectDataSource.readSnapshot()

        val volumeScore = TrainingLoadCalculator.hevyVolumeScore(
            goalCompleted = goal?.completed,
            goalTarget = goal?.target,
            totalWorkouts = stats?.totalWorkouts
        )
        // Zero cardio sessions is only a fact when Health Connect could have reported some.
        val cardioScore = if (health.isPermissionGranted) {
            TrainingLoadCalculator.cardioScore(health.cardioSessionsThisWeek)
        } else {
            null
        }
        val sleepScore = TrainingLoadCalculator.sleepScore(health.sleepHoursLastNight)

        val overall = TrainingLoadCalculator.overall(volumeScore, cardioScore, sleepScore)

        val label = TrainingLoadCalculator.label(overall)

        val detail = TrainingLoadCalculator.detail(
            volumeScore = volumeScore,
            hasHealthData = health.hasData,
            sleepHoursLastNight = health.sleepHoursLastNight,
            stepsToday = health.stepsToday,
            cardioSessionsThisWeek = health.cardioSessionsThisWeek
        )

        return TrainingLoadScore(
            overall = overall,
            hevyVolumeScore = volumeScore,
            cardioScore = cardioScore,
            sleepScore = sleepScore,
            label = label,
            detail = detail
        )
    }
}
