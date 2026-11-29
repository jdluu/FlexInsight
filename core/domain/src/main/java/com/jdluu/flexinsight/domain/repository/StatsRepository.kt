package com.jdluu.flexinsight.domain.repository

/**
 * Unified interface for statistics and data analysis, composing query and mutation contracts.
 */
interface StatsRepository : StatsQueryRepository, StatsMutationRepository
