package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import javax.inject.Inject

class GetMuscleRecoveryUseCase @Inject constructor(
    private val statsRepository: StatsQueryRepository
) {
    suspend operator fun invoke(): Map<MuscleGroup, Float> =
        statsRepository.getMuscleRecoveryStatus()
}
