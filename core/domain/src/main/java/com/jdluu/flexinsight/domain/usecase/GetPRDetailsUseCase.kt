package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.domain.model.PRDetails
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import javax.inject.Inject

class GetPRDetailsUseCase @Inject constructor(
    private val statsRepository: StatsQueryRepository
) {
    suspend operator fun invoke(limit: Int): List<PRDetails> =
        statsRepository.getPRsWithDetails(limit)
}
