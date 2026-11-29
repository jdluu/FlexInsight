package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.domain.model.MuscleGroupProgress
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import javax.inject.Inject

class GetMuscleGroupProgressUseCase @Inject constructor(
    private val statsRepository: StatsQueryRepository
) {
    suspend operator fun invoke(weeks: Int): List<MuscleGroupProgress> =
        statsRepository.getMuscleGroupProgress(weeks)
}
